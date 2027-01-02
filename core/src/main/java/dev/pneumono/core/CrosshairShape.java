package dev.pneumono.core;

import java.util.ArrayList;
import java.util.List;

/** The shapes of the client's own crosshair, in screen pixels around its middle. */
public enum CrosshairShape {
	CROSS, T_SHAPE, CIRCLE, DOT;

	/** A block of pixels, from the first corner up to but without the second. */
	public record Part(int x1, int y1, int x2, int y2, boolean outline) {}

	/**
	 * The crosshair as blocks that never overlap. The game may draw blocks of one frame in another order than they were given,
	 * and see-through colors get darker where two of them meet.
	 *
	 * @param gap between the middle and the arms. The circle and the dot have none
	 * @param outline how many pixels it is thick, or 0 for none
	 */
	public List<Part> parts(int size, int thickness, int gap, boolean dot, int outline) {
		int reach = size + thickness + gap + outline;
		int[][] pixels = new int[2 * reach][2 * reach];
		for (int y = -reach; y < reach; y++) {
			for (int x = -reach; x < reach; x++) {
				pixels[y + reach][x + reach] = covers(x, y, 0, size, thickness, gap, dot) ? 1 : outline > 0 && covers(x, y, outline, size, thickness, gap, dot) ? 2 : 0;
			}
		}
		return blocks(pixels, reach);
	}

	/** Whether the pixel belongs to the shape, made bigger by {@code grow} on each side. */
	private boolean covers(int x, int y, int grow, int size, int thickness, int gap, boolean dot) {
		int start = -(thickness / 2) - grow;
		int end = start + thickness + 2 * grow;
		boolean column = x >= start && x < end;
		boolean row = y >= start && y < end;
		if (dot && this != DOT && column && row) return true;
		return switch (this) {
			case CROSS -> column && onArm(y, true, grow, size, thickness, gap) || row && onArm(x, true, grow, size, thickness, gap);
			case T_SHAPE -> column && onArm(y, false, grow, size, thickness, gap) || row && onArm(x, true, grow, size, thickness, gap);
			case CIRCLE -> {
				double distance = Math.hypot(x + 0.5, y + 0.5);
				yield distance <= size + grow && distance > size - thickness - grow;
			}
			case DOT -> {
				int from = -(size / 2) - grow;
				int to = from + size + 2 * grow;
				yield x >= from && x < to && y >= from && y < to;
			}
		};
	}

	/** Whether a place along an axis is on the arm after the middle, or with {@code both} on the one before it. */
	private static boolean onArm(int at, boolean both, int grow, int size, int thickness, int gap) {
		int start = -(thickness / 2);
		int end = start + thickness;
		// Without a gap the arms meet, so the middle belongs to them.
		int from = gap == 0 ? start : end + gap;
		if (at >= from - grow && at < end + gap + size + grow) return true;
		return both && at >= start - gap - size - grow && at < start - gap + grow;
	}

	/** Rows of equal pixels, joined with the row above where that has the same ones. */
	private static List<Part> blocks(int[][] pixels, int reach) {
		List<Part> parts = new ArrayList<>();
		for (int y = 0; y < pixels.length; y++) {
			for (int x = 0; x < pixels.length; ) {
				int kind = pixels[y][x];
				int end = x + 1;
				while (end < pixels.length && pixels[y][end] == kind) end++;
				if (kind != 0) join(parts, new Part(x - reach, y - reach, end - reach, y - reach + 1, kind == 2));
				x = end;
			}
		}
		return parts;
	}

	private static void join(List<Part> parts, Part row) {
		for (int i = 0; i < parts.size(); i++) {
			Part above = parts.get(i);
			if (above.y2 != row.y1 || above.x1 != row.x1 || above.x2 != row.x2 || above.outline != row.outline) continue;
			parts.set(i, new Part(row.x1, above.y1, row.x2, row.y2, row.outline));
			return;
		}
		parts.add(row);
	}
}
