package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SightLinesTest {
	@Test
	void nothingInSightIsEverLeftOut() {
		Random random = new Random(5);
		long left = 0, all = 0;
		for (int i = 0; i < 150; i++) {
			TestWorld world = TestWorld.random(random, random.nextInt(3, 5), random.nextInt(2, 4), random.nextInt(5));
			double[] low = new double[3], high = new double[3];
			double size = random.nextInt(3) == 0 ? 0 : random.nextDouble() * random.nextDouble() * 4;
			for (int a = 0; a < 3; a++) {
				low[a] = random.nextDouble() * (world.blocks[a] - size);
				// Players can fly above the world, or fall out of it.
				if (a == 1 && random.nextInt(4) == 0) low[a] = random.nextBoolean() ? world.blocks[a] + 20 * random.nextDouble() : -20 * random.nextDouble() - size;
				high[a] = low[a] + size * random.nextDouble();
			}
			double thinnest = 1.0 / (4 << random.nextInt(7)), wide = 0.3 + random.nextDouble() * 2;
			byte[] seen = world.look(low, high, thinnest, wide);
			for (int eyes = 0; eyes < 6; eyes++) {
				double[] from = new double[3], to = new double[3];
				for (int a = 0; a < 3; a++) from[a] = eyes == 0 ? low[a] : eyes == 1 ? high[a] : low[a] + random.nextDouble() * (high[a] - low[a]);
				long[] found = new long[1];
				for (int line = 0; line < 4000; line++) {
					for (int a = 0; a < 3; a++) to[a] = random.nextGaussian();
					world.along(from, to, found);
				}
				for (int part = 0; part < seen.length; part++) {
					if ((found[0] >>> part & 1) != 0) assertEquals(1, seen[part], "world " + i + ", part " + part + ", eyes at " + from[0] + " " + from[1] + " " + from[2]);
				}
			}
			for (byte part : seen) left += 1 - part;
			all += seen.length;
		}
		// These worlds are small, so much of them is in sight. But if (nearly) everything always was, this test would be worth nothing.
		assertTrue(left > all / 5, left + " of " + all + " parts were left out");
	}

	/** The land that this is for: a hill, and caves under the ground that nobody can look into. */
	@Test
	void landBehindAHillAndUnderTheGroundIsLeftOut() {
		TestWorld world = new TestWorld(5, 4);
		for (int z = 0; z < 80; z++) for (int x = 0; x < 80; x++) for (int y = 0; y < (x >= 24 && x < 36 ? 60 : 44); y++) if (y > 34 || y % 7 != 0) world.put(world.solid, x, y, z);
		world.finish();
		byte[] seen = world.look(new double[] {5.3, 45.6, 40.3}, new double[] {5.4, 45.7, 40.4}, 1.0 / 64, 1);
		for (int z = 0; z < 5; z++) {
			for (int y = 0; y < 4; y++) {
				// The hill is in the second and third part, and what is behind it starts in the third.
				for (int x = 0; x < 5; x++) if (x != 2) assertEquals(x < 2 && (y == 2 || y == 3 && x == 1), seen[(z * 4 + y) * 5 + x] == 1, "part " + x + " " + y + " " + z);
			}
		}
	}

	/** One missing block is enough to look out of a closed room, but only at what is behind it. */
	@Test
	void aRoomWithOneHole() {
		TestWorld world = new TestWorld(3, 3);
		for (int z = 17; z < 31; z++) for (int y = 17; y < 31; y++) for (int x = 17; x < 31; x++) if (x == 17 || x == 30 || y == 17 || y == 30 || z == 17 || z == 30) world.put(world.solid, x, y, z);
		for (int z = 0; z < 48; z += 4) for (int y = 0; y < 48; y += 4) for (int x = 0; x < 48; x += 4) if (x < 12 || x > 34 || y < 12 || y > 34 || z < 12 || z > 34) world.put(world.drawn, x, y, z);
		world.finish();
		double[] low = {23.9, 23.9, 23.9}, high = {24.1, 24.1, 24.1};
		byte[] seen = world.look(low, high, 1.0 / 256, 0.5), expected = new byte[27];
		expected[13] = 1;
		assertArrayEquals(expected, seen);

		world.clear(30, 24, 24);
		world.finish();
		expected[14] = 1;
		assertArrayEquals(expected, world.look(low, high, 1.0 / 256, 0.5));
	}

	@Test
	void theLinesOfAPartAreRight() {
		Random random = new Random(3);
		for (double share : new double[] {0, 0.001, 0.02, 0.5, 1}) {
			long[] solid = new long[64], drawn = new long[64];
			boolean[][] solidLines = new boolean[3][256], drawnLines = new boolean[3][256];
			boolean[][][] quarters = new boolean[3][4][256];
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						int bit = PartBlocks.bit(x, y, z);
						int[] lines = {y << 4 | z, z << 4 | x, y << 4 | x}, along = {x, y, z};
						if (random.nextDouble() < share) {
							solid[bit >> 6] |= 1L << bit;
							for (int way = 0; way < 3; way++) solidLines[way][lines[way]] = drawnLines[way][lines[way]] = quarters[way][along[way] >> 2][lines[way]] = true;
						} else if (random.nextDouble() < share) {
							drawn[bit >> 6] |= 1L << bit;
							for (int way = 0; way < 3; way++) drawnLines[way][lines[way]] = true;
						}
					}
				}
			}
			PartBlocks part = PartBlocks.of(0, 0, 0, share == 0 ? null : solid, share == 0 ? null : drawn);
			assertEquals(share == 0, part.solid == null);
			for (int way = 0; way < 3; way++) {
				for (int line = 0; line < 256; line++) {
					assertEquals(drawnLines[way][line], bit(part.drawnLines, way * 256 + line));
					if (part.solid == null) continue;
					assertEquals(solidLines[way][line], bit(part.solidLines, way * 256 + line));
					for (int quarter = 0; quarter < 4; quarter++) assertEquals(quarters[way][quarter][line], bit(part.solidQuarters, (way * 4 + quarter) * 256 + line));
				}
			}
		}
	}

	private static boolean bit(long[] bits, int at) {
		return (bits[at >> 6] >>> at & 1) != 0;
	}
}
