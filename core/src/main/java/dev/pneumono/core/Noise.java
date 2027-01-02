package dev.pneumono.core;

/**
 * Numbers that look random but change smoothly from place to place. Hills and caves are made of them. This is Ken Perlin's well-known formula: space is divided into cubes, each corner of a cube points in
 * some direction, and what counts is how far away a place is from the corners along their directions. Several layers of that get added up, each with smaller hills than the one before.
 *
 * <p>The game works the numbers out one by one. Here they come for a whole column of places. Which cubes a column goes through and where its places are between the bottom and the top of a cube is the same for
 * all columns of a world, so that is only worked out once. Places in the same cube also share its corners. No number gets rounded in another way than in the usual formula, so the results are the same down
 * to the last bit.
 */
public final class Noise {
	/** Where the corners can point to: always to the middle of an edge of the cube. */
	private static final double[] X = {1, -1, 1, -1, 1, -1, 1, -1, 0, 0, 0, 0, 1, 0, -1, 0};
	private static final double[] Y = {1, 1, -1, -1, 0, 0, 0, 0, 1, -1, 1, -1, 1, -1, 1, -1};
	private static final double[] Z = {0, 0, 0, 0, 1, 1, -1, -1, 1, 1, -1, -1, 0, 1, 0, -1};
	/** The formula starts over after this many cubes. Far away from the middle, the numbers would not be exact enough otherwise. */
	private static final double ALL = 0x1p25;

	private final Layer[] layers;
	private final Heights[] heights;

	/**
	 * @param order the numbers from 0 to 255 in random order. They decide where the corners point to.
	 * @param x how far this layer is moved, and the same for y and z
	 * @param cubes how many cubes there are per step of one
	 * @param height the numbers get multiplied with this, and then with the weight
	 */
	public record Layer(byte[] order, double x, double y, double z, double cubes, double height, double weight) {}

	/** Where the places of a column are in the cubes of one layer. */
	private static final class Heights {
		final int[] cube;
		/** The first place in another cube after this one. */
		final int[] end;
		/** How far a place is above the bottom of its cube, how far below the top, and how much of each of the two counts. */
		final double[] low, high, mix;

		Heights(Layer layer, double[] places, double step) {
			int count = places.length;
			cube = new int[count];
			end = new int[count];
			low = new double[count];
			high = new double[count];
			mix = new double[count];
			double size = step * layer.cubes;
			for (int n = 0; n < count; n++) {
				double at = wrap(places[n] * layer.cubes) + layer.y;
				cube[n] = floor(at);
				low[n] = at - cube[n];
				mix[n] = fade(low[n]);
				if (size != 0) {
					double from = places[n] * layer.cubes;
					low[n] -= floor((from >= 0 && from < low[n] ? from : low[n]) / size + 1e-7F) * size;
				}
				high[n] = low[n] - 1;
			}
			for (int n = count - 1; n >= 0; n--) end[n] = n + 1 < count && cube[n + 1] == cube[n] ? end[n + 1] : n + 1;
		}
	}

	/**
	 * @param places how high the places of a column are
	 * @param step not zero if places that are less than this above each other get almost the same number. That makes the cliffs of the land.
	 */
	public Noise(Layer[] layers, double[] places, double step) {
		this.layers = layers;
		heights = new Heights[layers.length];
		for (int i = 0; i < layers.length; i++) heights[i] = new Heights(layers[i], places, step);
	}

	/** Adds the numbers for one column, from one place up to before another one. */
	public void add(double x, double z, int from, int to, double[] sums) {
		for (int i = 0; i < layers.length; i++) add(layers[i], heights[i], x, z, from, to, sums);
	}

	private static void add(Layer layer, Heights heights, double x, double z, int from, int to, double[] sums) {
		byte[] p = layer.order;
		double atX = wrap(x * layer.cubes) + layer.x, atZ = wrap(z * layer.cubes) + layer.z;
		int cubeX = floor(atX), cubeZ = floor(atZ);
		double x0 = atX - cubeX, z0 = atZ - cubeZ, x1 = x0 - 1, z1 = z0 - 1, u = fade(x0), w = fade(z0);
		int left = p[cubeX & 255], right = p[cubeX + 1 & 255];
		for (int n = from; n < to; ) {
			int cubeY = heights.cube[n], end = Math.min(to, heights.end[n]);
			int a = p[left + cubeY & 255] + cubeZ, b = p[right + cubeY & 255] + cubeZ, c = p[left + cubeY + 1 & 255] + cubeZ, d = p[right + cubeY + 1 & 255] + cubeZ;
			// A corner points along two sides of the cube at most. So one part of each number is the same for all heights, and the other one is the height or nothing.
			int to0 = p[a & 255] & 15, to1 = p[b & 255] & 15, to2 = p[c & 255] & 15, to3 = p[d & 255] & 15, to4 = p[a + 1 & 255] & 15, to5 = p[b + 1 & 255] & 15, to6 = p[c + 1 & 255] & 15, to7 = p[d + 1 & 255] & 15;
			mix(heights, n, end, u, w, X[to0] * x0 + Z[to0] * z0, Y[to0], X[to1] * x1 + Z[to1] * z0, Y[to1], X[to2] * x0 + Z[to2] * z0, Y[to2], X[to3] * x1 + Z[to3] * z0, Y[to3],
					X[to4] * x0 + Z[to4] * z1, Y[to4], X[to5] * x1 + Z[to5] * z1, Y[to5], X[to6] * x0 + Z[to6] * z1, Y[to6], X[to7] * x1 + Z[to7] * z1, Y[to7], layer.height, layer.weight, sums);
			n = end;
		}
	}

	private static void mix(Heights heights, int from, int to, double u, double w, double a, double ay, double b, double by, double c, double cy, double d, double dy, double e, double ey, double f, double fy,
			double g, double gy, double h, double hy, double height, double weight, double[] sums) {
		double[] low = heights.low, high = heights.high, mix = heights.mix;
		for (int n = from; n < to; n++) {
			double y0 = low[n], y1 = high[n], v = mix[n];
			double front = mix(v, mix(u, a + ay * y0, b + by * y0), mix(u, c + cy * y1, d + dy * y1)), back = mix(v, mix(u, e + ey * y0, f + fy * y0), mix(u, g + gy * y1, h + hy * y1));
			sums[n] += height * mix(w, front, back) * weight;
		}
	}

	private static double wrap(double place) {
		if (Math.abs(place) < ALL / 4) return place;
		double times = place / ALL + 0.5;
		long whole = (long) times;
		return place - (times < whole ? whole - 1 : whole) * ALL;
	}

	private static int floor(double number) {
		int whole = (int) number;
		return number < whole ? whole - 1 : whole;
	}

	private static double fade(double t) {
		return t * t * t * (t * (t * 6 - 15) + 10);
	}

	private static double mix(double t, double from, double to) {
		return from + t * (to - from);
	}
}
