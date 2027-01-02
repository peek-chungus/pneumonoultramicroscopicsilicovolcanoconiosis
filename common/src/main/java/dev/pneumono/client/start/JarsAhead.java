package dev.pneumono.client.start;

import dev.pneumono.core.EarlySwitch;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.JarFile;

/**
 * A start needs 12000 classes, with the ones that only Mixin reads. For each of them, Fabric Loader looks through a hundred jars, and Java
 * checks the signature if it is in Minecraft's own one. That takes up to a tenth of the time. So another thread makes a list of what is
 * in which jar, and the classes are read from there.
 *
 * <p>Our fabric.mod.json calls this an adapter for a language. It isn't one, but Fabric Loader makes those before any other code of a
 * mod runs and before Mixin reads its classes.
 */
public final class JarsAhead implements LanguageAdapter {
	/** So long after the first world has started, the game hardly needs any more classes, and the list goes. */
	private static final int KEEP_TICKS = 60 * 20;

	private static JarsAhead installed;

	private final ClassLoader jars = JarsAhead.class.getClassLoader().getParent();
	private final AtomicInteger read = new AtomicInteger();
	/** Null when nobody should look there. */
	private volatile JarList list = new JarList();
	/** Whether Fabric Loader has added the jars of the game. From then on, only mods may add more. */
	private volatile boolean complete;
	private boolean noted;
	private int ticks;

	/** The game works without this, so whatever goes wrong here must not stop it. */
	public JarsAhead() {
		try {
			if (!wanted() || "false".equals(System.getProperty("pneumono.jarsAhead")) || !(jars instanceof URLClassLoader)) return;
			Object transformer = FabricLoaderImpl.INSTANCE.getGameProvider().getEntrypointTransformer();
			Field field = transformer.getClass().getDeclaredField("patchedClasses");
			field.setAccessible(true);
			@SuppressWarnings("unchecked")
			Map<String, byte[]> patched = (Map<String, byte[]>) field.get(transformer);
			field.set(transformer, new Patched(patched));
			installed = this;
			thread("pneumono jars", this::readJars);
			thread("pneumono jar notes", this::readNotes);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			list = null;
		}
	}

	/** Whether the player wants a quick start. -Dpneumono.startAhead=false leaves the game's own start alone, and a number sets how many threads load classes. */
	static boolean wanted() {
		return !"false".equals(System.getProperty("pneumono.startAhead")) && !Boolean.getBoolean("pneumono.baseline")
				&& !EarlySwitch.turnedOff(FabricLoader.getInstance().getConfigDir().resolve("pneumono.json"), "quick_start");
	}

	private static void thread(String name, Runnable work) {
		Thread.ofPlatform().daemon().name(name).priority(Thread.NORM_PRIORITY).start(work);
	}

	/** The few classes of the game that Fabric Loader itself changes. For every class, it looks here first. */
	private final class Patched extends HashMap<String, byte[]> {
		Patched(Map<String, byte[]> patched) {
			super(patched);
		}

		/** Null if the class isn't in the list, or not yet. Then Fabric Loader looks for it as always. */
		@Override
		public byte[] get(Object name) {
			byte[] patched = super.get(name);
			JarList from = list;
			if (patched != null || from == null) return patched;
			byte[] bytes = from.read(((String) name).replace('.', '/') + ".class");
			if (bytes != null) read.incrementAndGet();
			return bytes;
		}
	}

	/** Fabric Loader adds the jars of mods first and those of the game a moment later. */
	private void readJars() {
		try {
			for (int done = 0; ; ) {
				boolean last = complete;
				JarList list = this.list;
				URL[] now = ((URLClassLoader) jars).getURLs();
				for (; done < now.length; done++) if (list == null || !list.add(now[done])) return;
				if (last) return;
				Thread.sleep(1);
			}
		} catch (IOException | InterruptedException | RuntimeException e) {
			// The list ends here. Classes that aren't in it are found as always.
		}
	}

	/**
	 * For the first class from a jar, Fabric Loader reads what the jar says about itself, and it remembers that. In the game's own jar these
	 * are 5 MB. The first other file from there has Java go through all of them again, to check who signed them.
	 */
	private void readNotes() {
		try {
			for (Path jar : FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getOrigin().getPaths()) {
				FabricLauncherBase.getLauncher().getManifest(jar);
				URI.create("jar:" + jar.toUri() + "!/" + JarFile.MANIFEST_NAME).toURL().openConnection().getInputStream().close();
			}
			for (URL url : ((URLClassLoader) jars).getURLs()) FabricLauncherBase.getLauncher().getManifest(Path.of(URI.create(url.toString())));
		} catch (IOException | RuntimeException e) {
			// Then this happens when they are needed.
		}
	}

	/** Fabric Loader has added the jars of the game. */
	static void complete() {
		if (installed != null) installed.complete = true;
	}

	/** Called in every tick. */
	public static void tick(boolean inWorld) {
		JarsAhead ahead = installed;
		if (ahead == null || ahead.list == null) return;
		if (!ahead.noted) EarlyStart.LOGGER.info("Quick start: read {} classes straight from their jars", ahead.read);
		ahead.noted = true;
		if (inWorld && ahead.ticks++ == KEEP_TICKS) off();
	}

	/** The start is over. */
	static void off() {
		if (installed != null) installed.list = null;
	}

	/** How many classes were read from here. */
	static int read() {
		return installed == null ? 0 : installed.read.get();
	}

	@Override
	public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
		throw new LanguageAdapterException("This isn't for a language");
	}
}
