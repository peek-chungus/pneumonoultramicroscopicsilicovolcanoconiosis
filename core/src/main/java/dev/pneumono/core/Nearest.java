package dev.pneumono.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the nearest one of many boxes, for points that are close together. A box goes from a lowest to a highest number in six
 * directions, for example from how warm to how warm and from how wet to how wet it is for a biome. The points are in columns: only the
 * depth changes in a column, but it changes a lot. Most boxes are too far away from all of the columns, and are left out once instead of
 * again for every point.
 */
public final class Nearest {
	public static final int DIRECTIONS = 6;
	public static final int DEPTH = 4;
	/** Boxes with different answers are just as near. */
	public static final int UNCLEAR = -1;
	private static final int BUNCH = 16;

	/** @param handicap how far the box is away in one more direction, whatever the point is */
	public record Box(long[] low, long[] high, long handicap, int answer) {
		/** How far it is from the nearest column between these two, not counting the depth. */
		long apart(long[] from, long[] to) {
			long sum = handicap * handicap;
			for (int i = 0; i < DIRECTIONS; i++) if (i != DEPTH) sum += square(Math.max(low[i] - to[i], from[i] - high[i]));
			return sum;
		}

		/** From the farthest one of the columns. */
		long most(long[] from, long[] to) {
			long sum = handicap * handicap;
			for (int i = 0; i < DIRECTIONS; i++) if (i != DEPTH) sum += square(Math.max(low[i] - from[i], to[i] - high[i]));
			return sum;
		}

		private static Box around(Box[] boxes, int from, int to) {
			long[] low = boxes[from].low.clone(), high = boxes[from].high.clone();
			long handicap = boxes[from].handicap;
			for (int n = from + 1; n < to; n++) {
				for (int i = 0; i < DIRECTIONS; i++) {
					low[i] = Math.min(low[i], boxes[n].low[i]);
					high[i] = Math.max(high[i], boxes[n].high[i]);
				}
				handicap = Math.min(handicap, boxes[n].handicap);
			}
			return new Box(low, high, handicap, UNCLEAR);
		}
	}

	private record Depths(long low, long high) {}

	/**
	 * All boxes that go from the same lowest to the same highest depth. Whatever the depth of a point is, only the one that is nearest in
	 * the other directions matters.
	 */
	private static final class Layer {
		final Depths depths;
		final Box[] boxes;
		/** Boxes that follow each other are mostly close together, so there is one big box around each bunch of them. */
		final Box[] bunches;

		Layer(Depths depths, List<Box> all) {
			this.depths = depths;
			boxes = all.toArray(Box[]::new);
			bunches = new Box[Math.ceilDiv(boxes.length, BUNCH)];
			for (int i = 0; i < bunches.length; i++) bunches[i] = Box.around(boxes, i * BUNCH, end(i));
		}

		int end(int bunch) {
			return Math.min(boxes.length, (bunch + 1) * BUNCH);
		}

		/** The boxes that are the nearest one of this layer for any of the columns. */
		Box[] near(long[] from, long[] to) {
			long[] apart = new long[bunches.length];
			int first = 0;
			for (int i = 0; i < bunches.length; i++) {
				apart[i] = bunches[i].apart(from, to);
				if (apart[i] < apart[first]) first = i;
			}
			// No column is farther than this from its nearest box.
			long most = Long.MAX_VALUE;
			for (int n = first * BUNCH; n < end(first); n++) most = Math.min(most, boxes[n].most(from, to));
			Box[] some = new Box[BUNCH];
			int count = 0;
			for (int i = 0; i < bunches.length; i++) {
				if (apart[i] > most) continue;
				for (int n = i * BUNCH; n < end(i); n++) {
					if (boxes[n].apart(from, to) > most) continue;
					most = Math.min(most, boxes[n].most(from, to));
					if (count == some.length) some = Arrays.copyOf(some, count * 2);
					some[count++] = boxes[n];
				}
			}
			int left = 0;
			for (int n = 0; n < count; n++) if (some[n].apart(from, to) <= most) some[left++] = some[n];
			return Arrays.copyOf(some, left);
		}
	}

	private final Layer[] layers;

	public Nearest(List<Box> boxes) {
		Map<Depths, List<Box>> all = new LinkedHashMap<>();
		for (Box box : boxes) all.computeIfAbsent(new Depths(box.low[DEPTH], box.high[DEPTH]), depths -> new ArrayList<>()).add(box);
		layers = all.entrySet().stream().map(entry -> new Layer(entry.getKey(), entry.getValue())).toArray(Layer[]::new);
	}

	private static long square(long distance) {
		return distance <= 0 ? 0 : distance * distance;
	}

	/** Leaves out all boxes that are not the nearest one for any column between these two. */
	public Some near(long[] from, long[] to) {
		Box[][] boxes = new Box[layers.length][];
		for (int n = 0; n < layers.length; n++) boxes[n] = layers[n].near(from, to);
		return new Some(boxes);
	}

	/** The boxes that are left. */
	public final class Some {
		private final Box[][] boxes;
		/** For the nearest box of every layer. */
		private final long[] apart = new long[layers.length];
		private final int[] answers = new int[layers.length];

		private Some(Box[][] boxes) {
			this.boxes = boxes;
		}

		/** From here on, it's about points in this column. */
		public void column(long[] column) {
			for (int n = 0; n < layers.length; n++) {
				long least = Long.MAX_VALUE;
				int answer = UNCLEAR;
				for (Box box : boxes[n]) {
					long distance = box.apart(column, column);
					if (distance < least) {
						least = distance;
						answer = box.answer;
					} else if (distance == least && box.answer != answer) {
						answer = UNCLEAR;
					}
				}
				apart[n] = least;
				answers[n] = answer;
			}
		}

		/** The answer of the box that is nearest to the point at this depth. */
		public int at(long depth) {
			long least = Long.MAX_VALUE;
			int answer = UNCLEAR;
			for (int n = 0; n < layers.length; n++) {
				Depths depths = layers[n].depths;
				long distance = apart[n] + square(Math.max(depths.low - depth, depth - depths.high));
				if (distance < least) {
					least = distance;
					answer = answers[n];
				} else if (distance == least && answers[n] != answer) {
					answer = UNCLEAR;
				}
			}
			return answer;
		}
	}
}
