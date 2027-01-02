package dev.pneumono.core;

/**
 * How many ticks the server does in a second. A server tells everyone about once a second how old its world is, in ticks. How much
 * that grows in a second is the answer. Nothing is sent or asked for that.
 */
public final class TpsEstimate {
	private static final long SECOND = 1_000_000_000L;
	/** Longer makes the number calmer, but it also notices lag later. */
	private static final long WINDOW = 10 * SECOND;
	/** In less time than this, a delay on the way counts for too much. */
	private static final long ENOUGH = 5 * SECOND / 2;
	/** A server that is silent for this long doesn't tell its time at all. */
	private static final long SILENT = 30 * SECOND;
	/** Two messages with the same age are only one that was repeated, unless there is this much time between them. */
	private static final long REPEATED = SECOND / 2;
	/** No server gets this much older in a second. It is another one behind the same address then. */
	private static final int MOST = 1000;
	/** Messages arrive a little unevenly, so nearly full speed is full speed. */
	private static final double ALMOST = 0.1;

	private final long[] times = new long[32];
	private final long[] ages = new long[32];
	private int count;

	/** The player goes to another server. */
	public synchronized void restart() {
		count = 0;
	}

	/** The server said how old its world is. */
	public synchronized void told(long age, long now) {
		if (count > 0) {
			long passed = now - times[count - 1], ticks = age - ages[count - 1];
			if (ticks == 0 && passed < REPEATED) return;
			// Some servers let the time stand still, which says nothing about their speed.
			if (ticks <= 0 || ticks > MOST * (1 + passed / SECOND)) count = 0;
		}
		int old = 0;
		// The newest one that is older than the window stays, as the start of it.
		while (old < count - 1 && now - times[old + 1] >= WINDOW) old++;
		if (count - old == times.length) old++;
		count -= old;
		System.arraycopy(times, old, times, 0, count);
		System.arraycopy(ages, old, ages, 0, count);
		times[count] = now;
		ages[count++] = age;
	}

	/** Ticks per second, or -1 while nobody knows. {@code full} is how many the server does when it keeps up. */
	public synchronized double get(double full, long now) {
		if (count < 2 || now - times[count - 1] > SILENT) return -1;
		long passed = times[count - 1] - times[0], ticks = ages[count - 1] - ages[0];
		if (passed < ENOUGH) return -1;
		long usual = 0;
		for (int i = 1; i < count; i++) usual = Math.max(usual, ages[i] - ages[i - 1]);
		// While the next message is late, the server can't have done more than what is missing for it.
		double tps = Math.min(ticks / (double) passed, (ticks + usual) / (double) (now - times[0])) * SECOND;
		return tps > full - ALMOST ? full : tps;
	}
}
