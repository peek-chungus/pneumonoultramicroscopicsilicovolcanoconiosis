package dev.pneumono.core;

import java.util.Arrays;

/**
 * Remembers a number for places in a world until it is told to forget them. It has a fixed size, so it can also forget a place
 * by itself when another one needs the room. For one thread.
 */
public final class PlaceMemory {
	public static final int UNKNOWN = -1;

	private final long[] places;
	/** In which round a place was remembered. Whatever is not from the current round is forgotten. */
	private final int[] rounds;
	private final int[] numbers;
	private final int shift;
	private int round = 1;

	/** @param bits room for 2 to the power of this many places */
	public PlaceMemory(int bits) {
		places = new long[1 << bits];
		rounds = new int[1 << bits];
		numbers = new int[1 << bits];
		shift = 64 - bits;
	}

	/** The number for this place, or UNKNOWN. */
	public int get(long place) {
		int i = index(place);
		return rounds[i] == round && places[i] == place ? numbers[i] : UNKNOWN;
	}

	/** @param number 0 or more */
	public void put(long place, int number) {
		int i = index(place);
		places[i] = place;
		rounds[i] = round;
		numbers[i] = number;
	}

	public void forget(long place) {
		int i = index(place);
		if (places[i] == place) rounds[i] = 0;
	}

	public void forgetAll() {
		if (++round != 0) return;
		// After four billion rounds the old ones would count again.
		Arrays.fill(rounds, 0);
		round = 1;
	}

	/** Places next to each other differ in a few bits only. The multiplication spreads those over the whole table. */
	private int index(long place) {
		return (int) (place * 0x9E3779B97F4A7C15L >>> shift);
	}
}
