package dev.pneumono.core;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * Remembers heights of the land, so that they get worked out once and not again for every chunk around. Any number of threads can use it at the same time without waiting for each other. It forgets
 * a place when another one far away needs the room, but it never gives the height of another place.
 */
public final class HeightMemory {
	/** Stands for a place that is not known. */
	public static final int UNKNOWN = Integer.MIN_VALUE;
	/** Two places need the same room only if they are at least this far apart. */
	static final int SIZE = 256;
	private static final VarHandle NUMBER = MethodHandles.arrayElementVarHandle(long[].class);

	/** Each number has 24 bits for x, 24 bits for z, and 16 bits for the height, where 0 means nothing. */
	private final long[] numbers = new long[SIZE * SIZE];

	private static int room(int x, int z) {
		return (x & SIZE - 1) * SIZE + (z & SIZE - 1);
	}

	private static long place(int x, int z) {
		return (x & 0xFFFFFFL) << 40 | (z & 0xFFFFFFL) << 16;
	}

	/** The height at a place, or {@link #UNKNOWN}. The place has to be between -8,388,608 and 8,388,607 in both directions. */
	public int get(int x, int z) {
		long number = (long) NUMBER.getOpaque(numbers, room(x, z)) ^ place(x, z);
		return number > 0 && number <= 0xFFFF ? (int) number - 0x8000 : UNKNOWN;
	}

	/** Heights below -32,767 or above 32,767 are not kept. */
	public void put(int x, int z, int height) {
		if (height > -0x8000 && height < 0x8000) NUMBER.setOpaque(numbers, room(x, z), place(x, z) | height + 0x8000);
	}
}
