package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;

/** Moves from 0 to 1 while something is so, and back again when it is not. Fast at first and then slower, in about a sixth of a second. */
public final class Motion {
	private static final double SPEED = 1 / 0.045e9;
	/** Something that was not drawn for this long starts again from 0. Longer than any frame, or a very slow PC would never see it. */
	private static final long GONE = 5_000_000_000L;

	private float value;
	private long last;

	/** For something that comes up lit by nothing, like a button. */
	public float go(boolean on) {
		return go(on, 0);
	}

	/** For something that comes up as it is, like a switch. */
	float at(boolean on) {
		return go(on, on ? 1 : 0);
	}

	private float go(boolean on, float first) {
		long now = System.nanoTime(), since = now - last;
		boolean fresh = last == 0 || since > GONE;
		last = now;
		float to = on ? 1 : 0;
		if (!Modules.LOOK.animated.get()) return value = to;
		if (fresh) {
			return value = first;
		}
		value += (float) ((to - value) * (1 - Math.exp(-since * SPEED)));
		if (Math.abs(to - value) < 0.004F) value = to;
		return value;
	}

	/** Follows a place. It jumps there if nothing was shown before. */
	float follow(float to) {
		long now = System.nanoTime(), since = now - last;
		boolean fresh = last == 0 || since > GONE;
		last = now;
		if (fresh || !Modules.LOOK.animated.get()) return value = to;
		value += (float) ((to - value) * (1 - Math.exp(-since * SPEED)));
		if (Math.abs(to - value) < 0.1F) value = to;
		return value;
	}

	/** Where it is, without going on. */
	float now() {
		return value;
	}

	/** Begins with the first step again. */
	public void restart() {
		last = 0;
	}
}
