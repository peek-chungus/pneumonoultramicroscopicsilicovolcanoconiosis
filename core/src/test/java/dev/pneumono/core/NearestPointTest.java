package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NearestPointTest {
	@Test
	void findsTheNearestOfEightMovedPoints() {
		Random random = new Random(1);
		NearestPoint nearest = new NearestPoint();
		for (int round = 0; round < 500; round++) {
			double[][] points = new double[8][];
			for (int point = 0; point < 8; point++) {
				// Some points stay where they are, so that others are just as near.
				double[] move = random.ints(3, 0, 1024).mapToDouble(n -> n < 300 ? 0 : (n / 1024.0 - 0.5) * 0.9).toArray();
				nearest.move(point, move[0], move[1], move[2]);
				points[point] = new double[] {(point >> 2) - move[0], (point >> 1 & 1) - move[1], (point & 1) - move[2]};
			}
			for (int n = 0; n < 64; n++) {
				int x = n >> 4, y = n >> 2 & 3, z = n & 3, expected = 0;
				for (int point = 1; point < 8; point++) if (apart(points[point], x, y, z) < apart(points[expected], x, y, z) - 1e-9) expected = point;
				int found = nearest.to(x, y, z);
				if (Math.abs(apart(points[found], x, y, z) - apart(points[expected], x, y, z)) > 1e-9) assertEquals(expected, found);
			}
		}
		for (int point = 0; point < 8; point++) nearest.move(point, 0, 0, 0);
		assertEquals(0, nearest.to(2, 2, 2));
		assertEquals(0, nearest.to(1, 2, 0));
		assertEquals(5, nearest.to(3, 1, 3));
	}

	private static double apart(double[] point, int x, int y, int z) {
		return Math.pow(x / 4.0 - point[0], 2) + Math.pow(y / 4.0 - point[1], 2) + Math.pow(z / 4.0 - point[2], 2);
	}
}
