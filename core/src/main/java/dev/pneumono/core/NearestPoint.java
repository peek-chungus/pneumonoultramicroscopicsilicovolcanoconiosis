package dev.pneumono.core;

/**
 * Borders between biomes are ragged: there is a point every four blocks, each of them is moved a bit to somewhere else, and a block
 * belongs to the nearest one. This is about the 4x4x4 blocks that have the same eight points around them.
 */
public final class NearestPoint {
	private static final int BLOCKS = 4, POINTS = 8;
	/** For every point, how far apart it is from the blocks in one direction, squared. */
	private final double[] x = new double[POINTS * BLOCKS], y = new double[POINTS * BLOCKS], z = new double[POINTS * BLOCKS];

	/**
	 * @param point 4 for the ones at the far end in the direction x, plus 2 for the upper ones, plus 1 for the ones at the far end in the
	 * direction z
	 * @param moveX where the point has moved, with 1 for the way to the next point
	 */
	public void move(int point, double moveX, double moveY, double moveZ) {
		for (int block = 0; block < BLOCKS; block++) {
			x[point * BLOCKS + block] = square(block, point >> 2, moveX);
			y[point * BLOCKS + block] = square(block, point >> 1 & 1, moveY);
			z[point * BLOCKS + block] = square(block, point & 1, moveZ);
		}
	}

	private static double square(int block, int end, double move) {
		double apart = block / (double) BLOCKS - end + move;
		return apart * apart;
	}

	/** The nearest point to a block. The first one if several are just as near. */
	public int to(int blockX, int blockY, int blockZ) {
		int nearest = 0;
		double least = Double.POSITIVE_INFINITY;
		for (int point = 0; point < POINTS; point++) {
			double apart = x[point * BLOCKS + blockX] + y[point * BLOCKS + blockY] + z[point * BLOCKS + blockZ];
			if (apart < least) {
				least = apart;
				nearest = point;
			}
		}
		return nearest;
	}
}
