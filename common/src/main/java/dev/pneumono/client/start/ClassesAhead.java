package dev.pneumono.client.start;

import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * Loads the game's classes on spare processor cores, shortly before the main thread needs them. Loading a class runs none of
 * its code, so the game still does the same things in the same order. It only waits less for its files.
 *
 * <p>Classes that mods change are left to the main thread, unless {@link KeptClasses} has them. Changing a class happens under
 * one lock for the whole game and can load further classes, so two threads that do it can end up waiting for each other
 * forever. The children of such a class are left alone too until the main thread has loaded it, because loading a child loads
 * its parents.
 */
public final class ClassesAhead {
	private static final int WAITING = 0, TAKEN = 1, CHANGED = 2, LOADED = 3;
	private static final long MAX_NANOS = 30_000_000_000L;
	/** After this many classes a thread looks again at the ones it had to skip, because those are needed sooner. */
	private static final int BATCH = 64;

	private static volatile ClassesAhead latest;

	private final long start = System.nanoTime();
	private final FabricLauncher launcher = FabricLauncherBase.getLauncher();
	private final String[] names;
	private final int[][] parents;
	private final boolean[] isParent;
	/** For a class that the game loads after one of its nested classes: those nested classes. */
	private final Map<Integer, List<String>> nestedBefore = new HashMap<>();
	/** Getting a class ready can load any other one, also one that mods change. So this has to wait for a start in which Mixin has nothing to do. */
	private final boolean makeReady = KeptClasses.complete();
	/** For each class the ones with its lambdas. */
	private final Map<String, List<String>> lambdas = makeReady ? KeptClasses.lambdas() : Map.of();
	private final AtomicIntegerArray state;
	private final AtomicInteger running;
	private final AtomicInteger loaded = new AtomicInteger(), missing = new AtomicInteger();
	private volatile String result;

	private ClassesAhead(List<String> lines, int threads) {
		names = new String[lines.size()];
		parents = new int[names.length][];
		isParent = new boolean[names.length];
		state = new AtomicIntegerArray(names.length);
		running = new AtomicInteger(threads);
		Map<String, List<String>> nested = new HashMap<>();
		for (int i = 0; i < names.length; i++) {
			String[] words = lines.get(i).split(" ");
			names[i] = ClassList.name(words[0]);
			int nest = names[i].indexOf('$');
			if (nest > 0) nested.computeIfAbsent(names[i].substring(0, nest), outer -> new ArrayList<>()).add(names[i]);
			else if (nested.containsKey(names[i])) nestedBefore.put(i, List.copyOf(nested.get(names[i])));
			parents[i] = new int[words.length - 1];
			for (int p = 0; p < parents[i].length; p++) isParent[parents[i][p] = Integer.parseInt(words[p + 1])] = true;
		}
	}

	static void start(int threads) {
		if (threads <= 0) return;
		thread(0, () -> {
			try {
				ClassesAhead ahead = new ClassesAhead(ClassList.read("start-ahead.txt"), threads);
				latest = ahead;
				for (int i = 1; i < threads; i++) thread(i, ahead::run);
				ahead.run();
			} catch (Exception | LinkageError e) {
				EarlyStart.LOGGER.warn("Quick start could not load classes ahead; the game starts as normal", e);
			}
		});
	}

	private static void thread(int number, Runnable work) {
		Thread.ofPlatform().daemon().name("pneumono classes " + number).start(work);
	}

	/** What the last start did, for the tests. Null while it is still going on. */
	public static String result() {
		ClassesAhead ahead = latest;
		return ahead == null ? null : ahead.result;
	}

	private void run() {
		try {
			int first = 0;
			while (first < names.length && System.nanoTime() - start < MAX_NANOS) {
				while (first < names.length && state.get(first) >= CHANGED) first++;
				if (!round(first)) Thread.sleep(10);
			}
		} catch (InterruptedException | RuntimeException | LinkageError e) {
			EarlyStart.LOGGER.warn("Quick start stopped loading classes ahead", e);
		}
		if (running.decrementAndGet() > 0) return;
		int changed = 0, left = 0;
		for (int i = 0; i < names.length; i++) {
			if (state.get(i) == CHANGED) changed++;
			if (state.get(i) == WAITING) left++;
		}
		result = "loaded " + loaded + " classes ahead of time in " + (System.nanoTime() - start) / 1_000_000 + " ms, " + missing + " not found, " + changed
				+ " changed by mods, " + left + " left out";
		EarlyStart.LOGGER.info("Quick start: {}", result);
	}

	/** Loads the next classes that can be loaded, in the order the game needs them. Returns false if there were none. */
	private boolean round(int first) {
		for (int i = 0; i < names.length; i++) if (isParent[i] && state.get(i) == CHANGED && launcher.isClassLoaded(names[i])) state.set(i, LOADED);
		int done = 0;
		for (int i = first; i < names.length && done < BATCH; i++) {
			if (state.get(i) != WAITING || !parentsLoaded(i) || !state.compareAndSet(i, WAITING, TAKEN)) continue;
			if (changed(i)) {
				state.set(i, CHANGED);
				continue;
			}
			(load(names[i]) ? loaded : missing).incrementAndGet();
			for (String extra : lambdas.getOrDefault(names[i], List.of())) load(extra);
			state.set(i, LOADED);
			done++;
		}
		return done > 0;
	}

	private boolean load(String name) {
		Class<?> type;
		try {
			type = Class.forName(name, false, ClassesAhead.class.getClassLoader());
		} catch (ClassNotFoundException | LinkageError e) {
			return false;
		}
		try {
			// Java gets a class ready to run when it is first used, which takes half as long as loading it. Asking for the constructors does that now.
			if (makeReady) type.getConstructors();
		} catch (LinkageError e) {
			// The game finds that out by itself if it uses this class.
		}
		return true;
	}

	/** When a mod adds a class of its own to a nested one, the class around it changes too, unless it is loaded already. */
	private boolean changed(int i) {
		return KeptClasses.needsMixin(names[i]) || nestedBefore.getOrDefault(i, List.of()).stream().anyMatch(KeptClasses::needsMixin);
	}

	private boolean parentsLoaded(int i) {
		for (int p : parents[i]) if (state.get(p) != LOADED) return false;
		return true;
	}
}
