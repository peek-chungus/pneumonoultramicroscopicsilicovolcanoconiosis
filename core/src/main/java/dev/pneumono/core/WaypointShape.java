package dev.pneumono.core;

import dev.pneumono.core.Waypoint.Spot;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The outside of some blocks as one body: where two of them touch, there is no side and no edge. Sides and edges that go on over
 * several blocks are one piece. The axes are 0 for x, 1 for y and 2 for z.
 */
public final class WaypointShape {
	/** How many numbers a side and an edge have. */
	public static final int SIDE = 6, EDGE = 6;
	/** What an edge has next to it: a side that looks up or down one of the two other axes. */
	public static final int FIRST_UP = 1, FIRST_DOWN = 2, SECOND_UP = 4, SECOND_DOWN = 8;

	/** The axis it looks along, 1 if it looks up that axis and 0 if down, its lowest corner, and how long it is along the axis after that one. Along the third it is 1. */
	public final int[] sides;
	/** Its axis, its lowest end, its length, and which sides it has next to it. */
	public final int[] edges;
	public final int lowX, lowY, lowZ, highX, highY, highZ;

	WaypointShape(Set<Spot> spots) {
		int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		for (Spot s : spots) for (int axis = 0; axis < 3; axis++) {
			low[axis] = Math.min(low[axis], get(s, axis));
			high[axis] = Math.max(high[axis], get(s, axis) + 1);
		}
		lowX = low[0];
		lowY = low[1];
		lowZ = low[2];
		highX = high[0];
		highY = high[1];
		highZ = high[2];
		sides = sides(spots);
		edges = edges(spots);
	}

	private static int get(Spot s, int axis) {
		return axis == 0 ? s.x() : axis == 1 ? s.y() : s.z();
	}

	private static Spot step(Spot s, int axis, int by) {
		return s.plus(axis == 0 ? by : 0, axis == 1 ? by : 0, axis == 2 ? by : 0);
	}

	private static int[] sides(Set<Spot> spots) {
		Numbers out = new Numbers();
		for (Spot s : spots) for (int axis = 0; axis < 3; axis++) for (int up = 0; up < 2; up++) {
			int along = (axis + 1) % 3, way = up == 1 ? 1 : -1;
			if (!open(spots, s, axis, way) || open(spots, step(s, along, -1), axis, way)) continue;
			int length = 1;
			while (open(spots, step(s, along, length), axis, way)) length++;
			Spot corner = step(s, axis, up);
			out.add(axis, up, corner.x(), corner.y(), corner.z(), length);
		}
		return out.done();
	}

	/** Whether this is one of the blocks and has none next to it there. */
	private static boolean open(Set<Spot> spots, Spot s, int axis, int way) {
		return spots.contains(s) && !spots.contains(step(s, axis, way));
	}

	private static int[] edges(Set<Spot> spots) {
		Numbers out = new Numbers();
		for (int axis = 0; axis < 3; axis++) {
			int first = (axis + 1) % 3, second = (axis + 2) % 3;
			Set<Spot> starts = new HashSet<>();
			for (Spot s : spots) for (int i = 0; i < 4; i++) starts.add(step(step(s, first, i & 1), second, i >> 1));
			for (Spot s : starts) {
				int next = nextTo(spots, s, first, second);
				if (next == 0 || nextTo(spots, step(s, axis, -1), first, second) == next) continue;
				int length = 1;
				while (nextTo(spots, step(s, axis, length), first, second) == next) length++;
				out.add(axis, s.x(), s.y(), s.z(), length, next);
			}
		}
		return out.done();
	}

	/** The sides at this edge, or 0 if there is nothing or a side just goes on there. */
	private static int nextTo(Set<Spot> spots, Spot s, int first, int second) {
		// The four blocks around it, named after where they are along the two axes.
		boolean highHigh = spots.contains(s), lowHigh = spots.contains(step(s, first, -1)), highLow = spots.contains(step(s, second, -1)), lowLow = spots.contains(step(step(s, first, -1), second, -1));
		int found = 0;
		if (lowHigh != highHigh) found |= lowHigh ? FIRST_UP : FIRST_DOWN;
		if (lowLow != highLow) found |= lowLow ? FIRST_UP : FIRST_DOWN;
		if (highLow != highHigh) found |= highLow ? SECOND_UP : SECOND_DOWN;
		if (lowLow != lowHigh) found |= lowLow ? SECOND_UP : SECOND_DOWN;
		return (found & (FIRST_UP | FIRST_DOWN)) == 0 || (found & (SECOND_UP | SECOND_DOWN)) == 0 ? 0 : found;
	}

	private static final class Numbers {
		private int[] all = new int[64];
		private int count;

		void add(int... numbers) {
			if (count + numbers.length > all.length) all = Arrays.copyOf(all, 2 * all.length);
			System.arraycopy(numbers, 0, all, count, numbers.length);
			count += numbers.length;
		}

		int[] done() {
			return Arrays.copyOf(all, count);
		}
	}
}
