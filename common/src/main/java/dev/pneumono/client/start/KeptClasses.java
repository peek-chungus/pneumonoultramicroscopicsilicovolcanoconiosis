package dev.pneumono.client.start;

import com.llamalad7.mixinextras.sugar.impl.ref.LocalRefClassGenerator;
import dev.pneumono.core.Fingerprint;
import dev.pneumono.core.SavedSet;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.IExtensionRegistry;

import javax.management.JMException;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.zip.CRC32C;

/**
 * Mods change hundreds of the game's classes, and Mixin, which does it for them, works out all of them again on every start.
 * This keeps the finished classes for the next start.
 *
 * <p>The result for a class only depends on the class, on its mixins and on the other classes it uses, so kept classes are good
 * as long as all of these are the same. The names that Mixin makes up in every start appear in several classes, so all kept
 * classes come from one start, see {@link KeptClassesMaker}, and a start uses all of them or none. They stay on this computer.
 */
public final class KeptClasses implements IMixinTransformer {
	private static final String MAIN = "net.minecraft.client.main.Main";
	/** MixinExtras makes a class in this package when it first needs it. The set has a list of the needed ones under this name. */
	static final String REFS = "com.llamalad7.mixinextras.sugar.impl.ref.generated.";
	/** The set has a list under this name of all classes that used lambdas, and behind each the classes that {@link KeptLambdas} made for it. */
	static final String LAMBDAS = "lambdas";
	/** The log of the next start says this after a crash that a kept class may have caused. */
	private static final String BAD_CLASS = "The last game that used them could not use a class: ";
	/** What the log says about the set. When it is made, the log is closed already. */
	static final String NOTE = "note";
	private static final int MAKE_SECONDS = 8;
	/** For everything after the game. If it isn't gone 15 seconds after its last word, Minecraft thinks that it hangs. */
	private static final int END_SECONDS = 11;

	static KeptClasses installed;

	final IMixinTransformer mixin;
	final SavedSet set = new SavedSet(FabricLoader.getInstance().getGameDir().resolve(".pneumono/changed-classes.bin"));
	/** The jars that were there when this began to work. Mods can add more of them until the game's main class is loaded. */
	private final Set<Path> firstJars;
	private final CompletableFuture<Long> jars;
	private final CompletableFuture<Void> file;
	private final AtomicBoolean stopping = new AtomicBoolean();
	private final AtomicInteger loaded = new AtomicInteger();
	/** The mixins of every class that mods change, in the order in which they are applied. */
	final Map<String, List<IMixinInfo>> targets = new TreeMap<>();
	private final Set<String> packages = new HashSet<>();
	/** Classes that mods change but that aren't kept, and the classes around them. */
	private final Set<String> left = new HashSet<>();
	private boolean begun;
	/** Null if this start can't be compared with others. */
	Long fingerprint;
	volatile boolean used;
	private volatile boolean broken;
	private volatile boolean crashed;

	KeptClasses(IMixinTransformer mixin, Set<Path> jars) {
		this.mixin = mixin;
		firstJars = jars;
		this.jars = inBackground(() -> {
			Set<Path> all = new HashSet<>(jars);
			for (String path : System.getProperty("java.class.path").split(File.pathSeparator)) all.add(Path.of(path).toAbsolutePath().normalize());
			return fingerprint(all);
		});
		file = inBackground(() -> {
			set.read();
			return null;
		});
	}

	/** Has to happen before the game's first class is loaded. */
	static void install() {
		try {
			Object loader = get(FabricLauncherBase.getLauncher(), "classLoader");
			Field field = field(loader, "mixinTransformer");
			KeptClasses kept = new KeptClasses((IMixinTransformer) field.get(loader), jars());
			field.set(loader, kept);
			installed = kept;
		} catch (ReflectiveOperationException | RuntimeException e) {
			EarlyStart.LOGGER.warn("Quick start can't keep the classes that mods change", e);
		}
	}

	private static <T> CompletableFuture<T> inBackground(Supplier<T> work) {
		return CompletableFuture.supplyAsync(work, task -> Thread.ofPlatform().daemon().name("pneumono kept classes").start(task));
	}

	/** What the game and the mods are loaded from. Fabric Loader makes a new set when one is added. */
	@SuppressWarnings("unchecked")
	static Set<Path> jars() throws ReflectiveOperationException {
		return (Set<Path>) get(get(FabricLauncherBase.getLauncher(), "classLoader"), "codeSources");
	}

	private static long fingerprint(Set<Path> jars) {
		Fingerprint fingerprint = new Fingerprint();
		jars.stream().filter(Files::exists).mapToLong(path -> {
			try {
				return Fingerprint.of(path);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}).sorted().forEach(fingerprint::add);
		return fingerprint.value();
	}

	/** When the main class is loaded, all mods have had their chance to add mixins. */
	private void begin() {
		begun = true;
		try {
			long now = fingerprint();
			String unknown = unknown();
			if (unknown != null) {
				EarlyStart.LOGGER.info("Quick start: Mixin changes all classes itself because of {}", unknown);
				return;
			}
			fingerprint = now;
			file.join();
			if (!set.take(fingerprint)) {
				String reason = set.failure(fingerprint);
				if (reason != null) EarlyStart.LOGGER.info("Quick start: Mixin changes all classes itself this time. {}", reason);
				return;
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			EarlyStart.LOGGER.warn("Quick start can't use the classes it kept", e);
			return;
		}
		findLeft();
		used = true;
		EarlyStart.LOGGER.info("Quick start: {}", text(NOTE));
	}

	private void findLeft() {
		for (String target : targets.keySet()) {
			if (set.has(target)) continue;
			for (int at = target.length(); at > 0; at = target.lastIndexOf('$', at - 1)) left.add(target.substring(0, at));
		}
	}

	/** Something that could make Mixin's results differ from one start to the next, or null. */
	private String unknown() {
		for (IExtension extension : mixin.getExtensions().getExtensions()) {
			String name = extension.getClass().getName();
			if (!name.startsWith("org.spongepowered.asm.") && !name.startsWith("com.llamalad7.mixinextras.")) return name;
		}
		if (Mixins.getUnvisitedCount() > 0) return "mixins that a mod added late";
		// It has names in it that Mixin made up in this start, and kept classes only know the ones of their own.
		for (String target : targets.keySet()) if (FabricLauncherBase.getLauncher().isClassLoaded(target)) return target + ", which is loaded already";
		return System.getProperties().stringPropertyNames().stream().filter(name -> name.startsWith("mixin.debug") || name.startsWith("mixin.check")
				|| name.equals("mixin.hotSwap") || name.equals("mixin.dumpTargetOnFailure")).findFirst().map(name -> "the option " + name).orElse(null);
	}

	long fingerprint() throws ReflectiveOperationException {
		for (Object config : (List<?>) get(get(mixin, "processor"), "configs")) {
			packages.add(((IMixinConfig) config).getMixinPackage());
			@SuppressWarnings("unchecked")
			Map<String, List<IMixinInfo>> mapping = (Map<String, List<IMixinInfo>>) get(config, "mixinMapping");
			mapping.forEach((target, mixins) -> targets.computeIfAbsent(target, t -> new ArrayList<>()).addAll(mixins));
		}
		Set<Path> lateJars = new HashSet<>(jars());
		lateJars.removeAll(firstJars);
		Fingerprint all = new Fingerprint().add(jars.join()).add(fingerprint(lateJars)).add(System.getProperty("java.vm.version")).add(FabricLoader.getInstance().isDevelopmentEnvironment() ? 1 : 0);
		MixinEnvironment environment = MixinEnvironment.getCurrentEnvironment();
		for (MixinEnvironment.Option option : MixinEnvironment.Option.values()) all.add(environment.getOption(option) ? 1 : 0);
		targets.forEach((target, mixins) -> {
			mixins.sort(null);
			all.add(target);
			for (IMixinInfo info : mixins) all.add(info.getClassName());
		});
		return all.value();
	}

	@Override
	public byte[] transformClassBytes(String name, String transformedName, byte[] bytes) {
		if (!begun && name.equals(MAIN)) begin();
		if (bytes != null) loaded.incrementAndGet();
		if (!used) return mixin.transformClassBytes(name, transformedName, bytes);
		ByteBuffer kept = set.get(name);
		if (kept != null && kept.getInt() == check(bytes)) return kept.hasRemaining() ? copy(kept) : bytes;
		if (kept != null && !broken) {
			broken = true;
			EarlyStart.LOGGER.error("Quick start: {} isn't the class that it was when its changes were kept", name);
		}
		if (bytes == null && name.startsWith(REFS) && makeRef(name)) return new byte[0];
		return bytes == null || left(name) ? mixin.transformClassBytes(name, transformedName, bytes) : bytes;
	}

	/** The class as the next start will define it, or null if that isn't known. For {@link ArchiveRequest}, after a game that ended well. */
	byte[] nextTime(String name) throws IOException {
		byte[] bytes = FabricLauncherBase.getLauncher().getClassByteArray(name, true);
		ByteBuffer kept = set.get(name);
		if (kept != null) return kept.getInt() != check(bytes) ? null : kept.hasRemaining() ? copy(kept) : bytes;
		return left(name) ? null : bytes;
	}

	/** The kept classes that Mixin made up. The names of the ones in this start may be others. */
	List<String> madeUp() {
		return set.names().stream().filter(name -> !name.equals(REFS) && !name.equals(NOTE) && !name.equals(LAMBDAS) && set.get(name).getInt() == 0).toList();
	}

	private boolean left(String name) {
		if (set.has(name)) return broken;
		if (left.contains(name)) return true;
		for (String mixins : packages) if (name.startsWith(mixins)) return true;
		return false;
	}

	/** Whether Mixin still has to change this class in this start. */
	static boolean needsMixin(String name) {
		KeptClasses kept = installed;
		return kept != null && kept.used ? kept.left(name) : EarlyStart.changedByMods(name);
	}

	/** Whether this start doesn't need Mixin for any class of the game. */
	static boolean complete() {
		KeptClasses kept = installed;
		return kept != null && kept.used && kept.left.isEmpty();
	}

	static int check(byte[] bytes) {
		if (bytes == null) return 0;
		CRC32C crc = new CRC32C();
		crc.update(bytes);
		return (int) crc.getValue();
	}

	private static byte[] copy(ByteBuffer from) {
		byte[] bytes = new byte[from.remaining()];
		from.get(bytes);
		return bytes;
	}

	/** Has MixinExtras define one of its classes, as it would while changing a class that uses it. Whoever asked for it finds it loaded. */
	private boolean makeRef(String name) {
		Type type = refType(name);
		if (type == null) return false;
		// Mixin itself uses this lock while it changes a class.
		synchronized (mixin) {
			// MixinExtras gets ready when the first class is changed. With all of them kept, that didn't happen yet.
			for (IExtension extension : mixin.getExtensions().getExtensions()) {
				if (extension.getClass().getName().equals("com.llamalad7.mixinextras.service.ServiceInitializationExtension")) extension.preApply(null);
			}
			return LocalRefClassGenerator.getForType(type).equals(name.replace('.', '/'));
		}
	}

	/** What LocalIntRefImpl and the like have in them. */
	static Type refType(String name) {
		if (!name.startsWith(REFS + "Local") || !name.endsWith("RefImpl")) return null;
		String kind = name.substring(REFS.length() + 5, name.length() - 7);
		if (kind.isEmpty()) return Type.getType(Object.class);
		return Stream.of(Type.BOOLEAN_TYPE, Type.BYTE_TYPE, Type.CHAR_TYPE, Type.DOUBLE_TYPE, Type.FLOAT_TYPE, Type.INT_TYPE, Type.LONG_TYPE, Type.SHORT_TYPE)
				.filter(type -> type.getClassName().equalsIgnoreCase(kind)).findFirst().orElse(null);
	}

	/** The classes that MixinExtras makes and kept classes use, so that the main thread doesn't have to wait for them. */
	static void makeRefs() {
		KeptClasses kept = installed;
		if (kept != null && kept.used) kept.text(REFS).lines().forEach(name -> EarlyStart.load(name, false));
	}

	private String text(String name) {
		return new String(copy(set.get(name)), StandardCharsets.UTF_8);
	}

	/** The player closes the game. The rest has to wait until the window is gone. */
	public static void stopping() {
		KeptClasses kept = installed;
		if (kept != null && kept.fingerprint != null && !kept.stopping.getAndSet(true)) Runtime.getRuntime().addShutdownHook(new Thread(kept::stopped, "pneumono kept classes"));
	}

	public static void crashed(Throwable problem) {
		KeptClasses kept = installed;
		if (kept == null) return;
		kept.crashed = true;
		int depth = 0;
		for (Throwable cause = problem; kept.used && cause != null && depth < 20; cause = cause.getCause(), depth++) {
			if (!(cause instanceof LinkageError)) continue;
			try {
				kept.set.fail(kept.fingerprint, BAD_CLASS + cause);
			} catch (IOException e) {
				// The next start notices that this game didn't end well.
			}
			return;
		}
	}

	private void stopped() {
		if (crashed) return;
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(END_SECONDS);
		try {
			if (broken) {
				set.fail(fingerprint, "A class wasn't what it was when the changes to it were kept");
				return;
			}
			if (used) set.giveBack();
			Set<String> hosts = hosts();
			if (used ? tooFew(hosts) : set.wanted(fingerprint)) make(hosts);
			if (set.fits(fingerprint)) ArchiveRequest.send(this, loaded.get(), deadline);
		} catch (IOException | InterruptedException | JMException | RuntimeException e) {
			// The next start does without, and tries again when it stops.
		}
	}

	private void make(Set<String> hosts) throws IOException, InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(MAKE_SECONDS);
		try {
			set.save(fingerprint, inBackground(() -> new KeptClassesMaker(mixin, targets).make(hosts, deadline)).get(MAKE_SECONDS + 1, TimeUnit.SECONDS));
			findLeft();
		} catch (ExecutionException | TimeoutException e) {
			set.fail(fingerprint, "They could not be made: " + (e.getCause() == null ? e : e.getCause()));
		}
	}

	/** The classes that used lambdas in this game or an earlier one. None after a game that crashed because of a class, in case it was one of theirs. */
	private Set<String> hosts() {
		String failure = set.failure(fingerprint);
		if (failure != null && failure.startsWith(BAD_CLASS) || "false".equals(System.getProperty("pneumono.keepLambdas"))) return Set.of();
		Set<String> hosts = new TreeSet<>(lambdas().keySet());
		try {
			hosts.addAll(KeptLambdas.hosts(ArchiveRequest.inMemory().getOrDefault("knot", List.of())));
		} catch (JMException | RuntimeException e) {
			// Not every Java can say which classes it has. Then no lambdas are added, and the changed classes are kept all the same.
		}
		return hosts;
	}

	/** The first games may not get further than the title screen, and later ones use more lambdas. A set without any has none for a reason. */
	private static boolean tooFew(Set<String> hosts) {
		int kept = lambdas().size();
		return kept > 0 && hosts.size() > kept * 1.1;
	}

	/** All classes that used lambdas, and for each the classes with those that are kept. */
	static Map<String, List<String>> lambdas() {
		Map<String, List<String>> all = new TreeMap<>();
		KeptClasses kept = installed;
		if (kept != null && kept.used) kept.text(LAMBDAS).lines().forEach(line -> {
			String[] names = line.split(" ");
			all.put(names[0], List.of(names).subList(1, names.length));
		});
		return all;
	}

	static Object get(Object from, String name) throws ReflectiveOperationException {
		return field(from, name).get(from);
	}

	private static Field field(Object from, String name) throws NoSuchFieldException {
		for (Class<?> type = from.getClass(); type != null; type = type.getSuperclass()) {
			try {
				Field field = type.getDeclaredField(name);
				field.setAccessible(true);
				return field;
			} catch (NoSuchFieldException e) {
				// Perhaps its parent has it.
			}
		}
		throw new NoSuchFieldException(from.getClass() + " " + name);
	}

	@Override public void audit(MixinEnvironment environment) { mixin.audit(environment); }
	@Override public List<String> reload(String mixinClass, ClassNode classNode) { return mixin.reload(mixinClass, classNode); }
	@Override public boolean computeFramesForClass(MixinEnvironment environment, String name, ClassNode classNode) { return mixin.computeFramesForClass(environment, name, classNode); }
	@Override public byte[] transformClass(MixinEnvironment environment, String name, byte[] classBytes) { return mixin.transformClass(environment, name, classBytes); }
	@Override public boolean transformClass(MixinEnvironment environment, String name, ClassNode classNode) { return mixin.transformClass(environment, name, classNode); }
	@Override public boolean couldTransformClass(MixinEnvironment environment, String name) { return mixin.couldTransformClass(environment, name); }
	@Override public byte[] generateClass(MixinEnvironment environment, String name) { return mixin.generateClass(environment, name); }
	@Override public boolean generateClass(MixinEnvironment environment, String name, ClassNode classNode) { return mixin.generateClass(environment, name, classNode); }
	@Override public IExtensionRegistry getExtensions() { return mixin.getExtensions(); }
}
