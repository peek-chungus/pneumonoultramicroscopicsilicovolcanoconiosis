package dev.pneumono.core;

/** Some of the places in a column, from the first to the last. Most of the time they are next to each other. */
public final class Places {
	/** Only the first one. */
	static final Places FIRST = all(1);

	private int spans;
	/** A span goes from one place up to before another one. */
	final int[] from, to;

	Places(int size) {
		from = new int[size / 2 + 1];
		to = new int[size / 2 + 1];
	}

	public static Places all(int size) {
		Places places = new Places(size);
		for (int i = 0; i < size; i++) places.add(i);
		return places;
	}

	public int spans() {
		return spans;
	}

	public int from(int span) {
		return from[span];
	}

	/** The first place after a span. */
	public int to(int span) {
		return to[span];
	}

	void clear() {
		spans = 0;
	}

	/** It has to come after those that are in it already. */
	void add(int place) {
		if (spans > 0 && to[spans - 1] == place) {
			to[spans - 1]++;
			return;
		}
		from[spans] = place;
		to[spans++] = place + 1;
	}
}
