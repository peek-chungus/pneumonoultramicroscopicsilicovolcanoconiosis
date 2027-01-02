package dev.pneumono.core;

import java.util.random.RandomGenerator;

/** When the auto clicker clicks next. The game takes clicks once per tick, so all times are whole ticks. */
public final class ClickTimer {
	private static final int TICKS_PER_SECOND = 20;
	private int left;

	/** The next click comes at once. */
	public void restart() {
		left = 0;
	}

	/**
	 * Called once per tick. Returns whether to click in this one. A click that is due waits until it is allowed.
	 *
	 * @param seconds the time between two clicks
	 * @param spread how much shorter or longer than that it may be. Every time in between is as likely as the others
	 */
	public boolean tick(boolean allowed, double seconds, double spread, RandomGenerator random) {
		if (left > 0) left--;
		if (left > 0 || !allowed) return false;
		int shortest = ticks(seconds - spread), longest = ticks(seconds + spread);
		left = shortest + random.nextInt(longest - shortest + 1);
		return true;
	}

	private static int ticks(double seconds) {
		return Math.max(1, (int) Math.round(seconds * TICKS_PER_SECOND));
	}
}
