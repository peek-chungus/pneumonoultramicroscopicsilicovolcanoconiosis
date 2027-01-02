package dev.pneumono.client.start;

import dev.pneumono.core.ClassArchive;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.util.datafix.DataFixers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * The part of "Quick start" that runs before the window opens. Nothing else of the client is ready by then, and the game isn't
 * either, so this only uses its own classes and what it says it does.
 */
public final class EarlyStart implements PreLaunchEntrypoint {
	static final Logger LOGGER = LoggerFactory.getLogger("pneumono");
	/** Classes that code changed by mods calls while it runs. Loaded first, so that no two threads can wait for each other over them. */
	private static final List<String> USED_BY_CHANGED_CODE = List.of("injector.wrapoperation.Operation", "sugar.ref.LocalRef", "sugar.ref.LocalBooleanRef",
			"sugar.ref.LocalByteRef", "sugar.ref.LocalCharRef", "sugar.ref.LocalDoubleRef", "sugar.ref.LocalFloatRef", "sugar.ref.LocalIntRef",
			"sugar.ref.LocalLongRef", "sugar.ref.LocalShortRef");

	private static boolean quick;
	private static boolean threads;
	private static ExecutorService helper;
	private static CompletableFuture<Void> libraries = CompletableFuture.completedFuture(null);
	/** Whether the game loads all its libraries in one step. 1.21.11 loads each one when something needs it. */
	private static boolean ownStep;

	@Override
	public void onPreLaunch() {
		quick = JarsAhead.wanted();
		JarsAhead.complete();
		if (quick && !"false".equals(System.getProperty("pneumono.keepClasses"))) KeptClasses.install();
	}

	/** The first line of the game's main method. */
	public static void begin() {
		if (quick) SupportedFaces.start();
		if (quick && ClassArchive.used()) LOGGER.info("Quick start: Java has classes ready in an archive");
		int cores = Runtime.getRuntime().availableProcessors();
		threads = quick && cores > 2;
		if (!threads) return;
		helper = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("pneumono start").factory());
		loadWhatChangedCodeUses();
		helper.execute(KeptClasses::makeRefs);
		ClassesAhead.start(Integer.getInteger("pneumono.startAhead", Math.clamp(cores / 4, 1, 3)));
	}

	/** Has to happen on the main thread before another one loads classes. */
	public static void loadWhatChangedCodeUses() {
		for (String name : USED_BY_CHANGED_CODE) load("com.llamalad7.mixinextras." + name, true);
	}

	/** Whether this start may do things in another way than the game. Decided once, so that changing the setting has no effect until the next start. */
	public static boolean quick() {
		return quick;
	}

	/**
	 * 26.4.1 first loads its libraries for graphics and sound, which Windows checks one by one. The game's own setup, which comes
	 * next, does not use them. It waits for the data fixer before it opens the window, and with that for the libraries too.
	 */
	public static void loadLibraries(Runnable normal) {
		ownStep = true;
		Runnable all = () -> {
			normal.run();
			if (quick) FullSpeed.start();
		};
		if (threads && makeReady("start-libraries.txt")) libraries = CompletableFuture.runAsync(all, helper);
		else all.run();
	}

	/** Setting up the data fixer, which updates old worlds, takes the main thread half a second and nothing needs it until much later. */
	public static CompletableFuture<?> setUpDataFixer(Supplier<CompletableFuture<?>> normal) {
		if (quick && !ownStep) FullSpeed.start();
		CompletableFuture<?> types = threads && !changedByMods(DataFixers.class.getName()) && makeReady("start-shared.txt")
				? CompletableFuture.supplyAsync(normal, helper).thenCompose(future -> future) : normal.get();
		return types.thenCombine(libraries, (result, loaded) -> result);
	}

	/**
	 * Loads and sets up, on this thread, everything that work for the helper thread shares with the rest of the game. Otherwise
	 * each of the two could be setting up a class that the other one waits for.
	 */
	private static boolean makeReady(String list) {
		try {
			for (String line : ClassList.read(list)) {
				String[] words = line.split(" ");
				load(ClassList.name(words[1]), words[0].equals("use"));
			}
			return true;
		} catch (IOException e) {
			LOGGER.warn("Quick start: no list of shared classes", e);
			return false;
		}
	}

	/** The game writes a crash report nobody reads, so that a real one works later. That asks Windows about the hardware, which is slow. */
	public static void tryCrashReport(Runnable normal) {
		if (!threads) {
			normal.run();
			return;
		}
		helper.execute(normal);
		helper.shutdown();
	}

	static boolean changedByMods(String name) {
		MixinEnvironment environment = MixinEnvironment.getCurrentEnvironment();
		return ((IMixinTransformer) environment.getActiveTransformer()).couldTransformClass(environment, name);
	}

	static boolean load(String name, boolean use) {
		try {
			Class.forName(name, use, EarlyStart.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException | LinkageError e) {
			return false;
		}
	}
}
