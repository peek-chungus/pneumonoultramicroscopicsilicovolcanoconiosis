package dev.pneumono.client;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;

/** Does small jobs one after the other on a thread of its own. */
public final class BackgroundJobs {
	private final String what;
	/** Held while a job is being done. */
	private final Object working = new Object();
	private final Queue<Runnable> jobs = new ArrayDeque<>();
	private boolean running;

	/** @param what what the jobs make, for the log */
	public BackgroundJobs(String what) {
		this.what = what;
	}

	public synchronized void add(List<Runnable> more) {
		jobs.addAll(more);
		if (running || jobs.isEmpty()) return;
		running = true;
		start(what, this::work);
	}

	/**
	 * The thread is as important as most of the game's own. With a lower priority, a PC with few cores may not get to it for
	 * seconds, and it can have something locked that the picture waits for.
	 */
	public static Thread start(String what, Runnable work) {
		return Thread.ofPlatform().daemon().name("pneumono " + what).priority(Thread.NORM_PRIORITY).start(work);
	}

	/** Forgets the jobs that are left and waits for the one that is being done. After that, what they use can be freed. */
	public void stop() {
		synchronized (this) {
			jobs.clear();
		}
		synchronized (working) {
			// Nothing to do here but wait
		}
	}

	public synchronized boolean done() {
		return !running;
	}

	private void work() {
		long start = System.nanoTime();
		int count = 0;
		while (doNext()) count++;
		PneumonoClient.LOGGER.info("Made {} {} ahead of time in {} ms", count, what, (System.nanoTime() - start) / 1_000_000);
	}

	private boolean doNext() {
		synchronized (working) {
			Runnable job = next();
			if (job == null) return false;
			try {
				job.run();
			} catch (RuntimeException | LinkageError e) {
				// The game does the same work itself when it needs it, so that is where the error belongs
				PneumonoClient.LOGGER.debug("Could not make one of the {} ahead of time", what, e);
			}
			return true;
		}
	}

	private synchronized Runnable next() {
		Runnable job = jobs.poll();
		running = job != null;
		return job;
	}
}
