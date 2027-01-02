package dev.pneumono.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A shape made of lines, and its picture in any size with smooth edges. It is read from the path of an SVG picture, with only absolute
 * commands (M L H V C A Z) and two more: "O x y radius" is a circle and "R x y width height corner" a rounded rectangle.
 */
public final class Outline {
	/** Curves become straight pieces, this many for each quarter turn or curve. */
	private static final int PIECES = 10;
	/** Rows that are looked at within each row of dots, when a shape is filled. */
	private static final int FINER = 5;

	/** Each line is x, y, x, y and so on. */
	private final List<float[]> lines;

	private Outline(List<float[]> lines) {
		this.lines = lines;
	}

	public static Outline of(String path) {
		return new Outline(new Reader(path).read());
	}

	/**
	 * Draws the lines with round ends. The result has a byte for each dot, 0 where there is nothing and -1 (255) where all of it is covered.
	 *
	 * @param scale dots for each unit of the path
	 * @param width how wide the line is, in units of the path
	 */
	public byte[] stroke(int columns, int rows, float scale, float width) {
		byte[] dots = new byte[columns * rows];
		float half = width * scale / 2, reach = half + 1;
		for (float[] line : lines) {
			for (int i = 0; i + 3 < line.length || i == 0; i += 2) {
				int next = Math.min(i + 2, line.length - 2);
				float x1 = line[i] * scale, y1 = line[i + 1] * scale, x2 = line[next] * scale, y2 = line[next + 1] * scale;
				float dx = x2 - x1, dy = y2 - y1, length = dx * dx + dy * dy;
				int left = Math.max(0, (int) (Math.min(x1, x2) - reach)), right = Math.min(columns - 1, (int) (Math.max(x1, x2) + reach));
				int top = Math.max(0, (int) (Math.min(y1, y2) - reach)), bottom = Math.min(rows - 1, (int) (Math.max(y1, y2) + reach));
				for (int y = top; y <= bottom; y++) {
					for (int x = left; x <= right; x++) {
						float px = x + 0.5F - x1, py = y + 0.5F - y1;
						float along = length == 0 ? 0 : Math.clamp((px * dx + py * dy) / length, 0, 1);
						cover(dots, y * columns + x, half + 0.5F - (float) Math.hypot(px - along * dx, py - along * dy));
					}
				}
			}
		}
		return dots;
	}

	private static void cover(byte[] dots, int at, float part) {
		int value = Math.round(Math.clamp(part, 0, 1) * 255);
		if (value > (dots[at] & 255)) dots[at] = (byte) value;
	}

	/** Fills the shape. Lines that go the other way around cut a hole into it, as in letters. The result is like that of {@link #stroke}. */
	public byte[] fill(int columns, int rows, float scale) {
		float[] sums = new float[columns + 1];
		byte[] dots = new byte[columns * rows];
		// Where a row crosses the shape: the place, and whether the line goes up or down there.
		float[] places = new float[16];
		int[] ways = new int[16];
		for (int y = 0; y < rows; y++) {
			Arrays.fill(sums, 0);
			for (int part = 0; part < FINER; part++) {
				float at = (y + (part + 0.5F) / FINER) / scale;
				int count = 0;
				for (float[] line : lines) {
					for (int i = 0; i < line.length; i += 2) {
						int next = i + 2 < line.length ? i + 2 : 0;
						float y1 = line[i + 1], y2 = line[next + 1];
						if (y1 <= at == y2 <= at) continue;
						if (count == places.length) {
							places = Arrays.copyOf(places, count * 2);
							ways = Arrays.copyOf(ways, count * 2);
						}
						float place = (line[i] + (at - y1) / (y2 - y1) * (line[next] - line[i])) * scale;
						int slot = count++;
						for (; slot > 0 && places[slot - 1] > place; slot--) {
							places[slot] = places[slot - 1];
							ways[slot] = ways[slot - 1];
						}
						places[slot] = place;
						ways[slot] = y1 < y2 ? 1 : -1;
					}
				}
				for (int i = 0, inside = 0; i < count; i++) {
					if (inside != 0) span(sums, places[i - 1], places[i], columns);
					inside += ways[i];
				}
			}
			for (int x = 0; x < columns; x++) dots[y * columns + x] = (byte) Math.round(Math.clamp(sums[x] / FINER, 0, 1) * 255);
		}
		return dots;
	}

	private static void span(float[] sums, float from, float to, int columns) {
		from = Math.clamp(from, 0, columns);
		to = Math.clamp(to, 0, columns);
		int first = (int) from, last = (int) to;
		if (first == last) {
			sums[first] += to - from;
			return;
		}
		sums[first] += first + 1 - from;
		for (int x = first + 1; x < last; x++) sums[x]++;
		sums[last] += to - last;
	}

	private static final class Reader {
		private final String path;
		private final List<float[]> lines = new ArrayList<>();
		private float[] line = new float[64];
		private int size;
		private int at;

		Reader(String path) {
			this.path = path;
		}

		List<float[]> read() {
			char command = 0;
			while (skip()) {
				char c = path.charAt(at);
				if (Character.isLetter(c)) {
					command = c;
					at++;
				}
				switch (command) {
					case 'M' -> {
						end();
						add(number(), number());
						// More numbers after the first two are lines.
						command = 'L';
					}
					case 'L' -> add(number(), number());
					case 'H' -> add(number(), lastY());
					case 'V' -> add(lastX(), number());
					case 'C' -> curve(lastX(), lastY(), number(), number(), number(), number(), number(), number());
					case 'A' -> arc(lastX(), lastY(), number(), number(), number(), number() != 0, number() != 0, number(), number());
					case 'Z' -> {
						if (size > 0) add(line[0], line[1]);
						end();
						command = 0;
					}
					case 'O' -> circle(number(), number(), number());
					case 'R' -> rectangle(number(), number(), number(), number(), number());
					default -> throw new IllegalArgumentException("what is at " + at + " in " + path);
				}
			}
			end();
			return lines;
		}

		private boolean skip() {
			while (at < path.length() && (path.charAt(at) == ' ' || path.charAt(at) == ',')) at++;
			return at < path.length();
		}

		private float number() {
			skip();
			int from = at;
			if (at < path.length() && path.charAt(at) == '-') at++;
			while (at < path.length() && (Character.isDigit(path.charAt(at)) || path.charAt(at) == '.')) at++;
			return Float.parseFloat(path.substring(from, at));
		}

		private float lastX() {
			return line[size - 2];
		}

		private float lastY() {
			return line[size - 1];
		}

		private void add(float x, float y) {
			if (size == line.length) line = Arrays.copyOf(line, size * 2);
			line[size++] = x;
			line[size++] = y;
		}

		private void end() {
			if (size > 0) lines.add(Arrays.copyOf(line, size));
			size = 0;
		}

		private void curve(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3) {
			for (int i = 1; i <= PIECES; i++) {
				float t = i / (float) PIECES, s = 1 - t;
				float a = s * s * s, b = 3 * s * s * t, c = 3 * s * t * t, d = t * t * t;
				add(a * x0 + b * x1 + c * x2 + d * x3, a * y0 + b * y1 + c * y2 + d * y3);
			}
		}

		/** As the SVG standard says (appendix "Conversion from endpoint to center parameterization"), for circles without a turned axis. */
		private void arc(float x0, float y0, float rx, float ry, float turned, boolean large, boolean sweep, float x1, float y1) {
			if (rx != ry || turned != 0) throw new IllegalArgumentException("only round arcs: " + path);
			double hx = (x0 - x1) / 2.0, hy = (y0 - y1) / 2.0, distance = hx * hx + hy * hy;
			if (distance == 0) return;
			double r = Math.max(rx, Math.sqrt(distance));
			double k = Math.sqrt(Math.max(0, r * r / distance - 1)) * (large == sweep ? -1 : 1);
			double cx = k * hy + (x0 + x1) / 2.0, cy = -k * hx + (y0 + y1) / 2.0;
			double from = Math.atan2(y0 - cy, x0 - cx), turn = Math.atan2(y1 - cy, x1 - cx) - from;
			if (sweep && turn < 0) turn += 2 * Math.PI;
			if (!sweep && turn > 0) turn -= 2 * Math.PI;
			round(cx, cy, r, from, turn);
			line[size - 2] = x1;
			line[size - 1] = y1;
		}

		private void round(double cx, double cy, double r, double from, double turn) {
			int pieces = Math.max(1, (int) Math.ceil(Math.abs(turn) / (Math.PI / 2) * PIECES));
			for (int i = 1; i <= pieces; i++) {
				double angle = from + turn * i / pieces;
				add((float) (cx + r * Math.cos(angle)), (float) (cy + r * Math.sin(angle)));
			}
		}

		private void circle(float x, float y, float r) {
			end();
			add(x + r, y);
			round(x, y, r, 0, 2 * Math.PI);
			end();
		}

		private void rectangle(float x, float y, float w, float h, float r) {
			end();
			add(x + r, y);
			add(x + w - r, y);
			round(x + w - r, y + r, r, -Math.PI / 2, Math.PI / 2);
			add(x + w, y + h - r);
			round(x + w - r, y + h - r, r, 0, Math.PI / 2);
			add(x + r, y + h);
			round(x + r, y + h - r, r, Math.PI / 2, Math.PI / 2);
			add(x, y + r);
			round(x + r, y + r, r, Math.PI, Math.PI / 2);
			end();
		}
	}
}
