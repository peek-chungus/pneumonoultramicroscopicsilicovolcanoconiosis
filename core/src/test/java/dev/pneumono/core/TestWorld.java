package dev.pneumono.core;

import java.util.Random;

/** A small world, and the slow way to find out what is in sight in it: many lines from the eyes, block by block. */
final class TestWorld {
	final int width, height;
	final int[] blocks;
	final long[][] solid, drawn;
	final PartBlocks[] parts;
	/** For each block, the parts that have something drawn in it or right next to it. One bit for each part. */
	private final long[][] close;

	TestWorld(int width, int height) {
		this.width = width;
		this.height = height;
		blocks = new int[] {width << 4, height << 4, width << 4};
		solid = new long[width * height * width][64];
		drawn = new long[solid.length][64];
		parts = new PartBlocks[solid.length];
		close = new long[blocks[0] * blocks[1] * blocks[2]][];
	}

	int part(int x, int y, int z) {
		return ((z >> 4) * height + (y >> 4)) * width + (x >> 4);
	}

	boolean has(int x, int y, int z) {
		return x >= 0 && y >= 0 && z >= 0 && x < blocks[0] && y < blocks[1] && z < blocks[2];
	}

	void put(long[][] kind, int x, int y, int z) {
		if (!has(x, y, z)) return;
		int bit = PartBlocks.bit(x, y, z);
		kind[part(x, y, z)][bit >> 6] |= 1L << bit;
	}

	void clear(int x, int y, int z) {
		if (!has(x, y, z)) return;
		int bit = PartBlocks.bit(x, y, z);
		solid[part(x, y, z)][bit >> 6] &= ~(1L << bit);
		drawn[part(x, y, z)][bit >> 6] &= ~(1L << bit);
	}

	boolean is(long[][] kind, int x, int y, int z) {
		if (!has(x, y, z)) return false;
		int bit = PartBlocks.bit(x, y, z);
		return (kind[part(x, y, z)][bit >> 6] >>> bit & 1) != 0;
	}

	/** Call this after blocks were changed. */
	void finish() {
		for (int i = 0; i < parts.length; i++) finish(i);
	}

	void finish(int part) {
		int x = part % width, y = part / width % height, z = part / width / height;
		parts[part] = PartBlocks.of(x, y, z, solid[part].clone(), drawn[part].clone());
		for (int c = z * 16 - 1; c <= z * 16 + 16; c++) for (int b = y * 16 - 1; b <= y * 16 + 16; b++) for (int a = x * 16 - 1; a <= x * 16 + 16; a++) if (has(a, b, c)) close(a, b, c, part);
	}

	/** Whether this part has anything that could stick out into this block. */
	private void close(int x, int y, int z, int part) {
		boolean any = false;
		for (int c = z - 1; !any && c <= z + 1; c++) {
			for (int b = y - 1; !any && b <= y + 1; b++) {
				for (int a = x - 1; !any && a <= x + 1; a++) any = has(a, b, c) && part(a, b, c) == part && (is(solid, a, b, c) || is(drawn, a, b, c));
			}
		}
		int at = (z * blocks[1] + y) * blocks[0] + x;
		if (any && close[at] == null) close[at] = new long[parts.length + 63 >> 6];
		if (any) close[at][part >> 6] |= 1L << part;
		else if (close[at] != null) close[at][part >> 6] &= ~(1L << part);
	}

	/** Adds all parts that a line from there comes across, until it gets to a solid block or leaves the world. */
	void along(double[] from, double[] to, long[] found) {
		int[] block = new int[3], step = new int[3];
		double[] next = new double[3], more = new double[3];
		for (int i = 0; i < 3; i++) {
			block[i] = (int) Math.floor(from[i]);
			step[i] = to[i] > 0 ? 1 : -1;
			more[i] = Math.abs(1 / to[i]);
			next[i] = ((to[i] > 0 ? block[i] + 1 : block[i]) - from[i]) / to[i];
		}
		boolean first = true;
		while (block[0] >= 0 && block[0] < blocks[0] && block[2] >= 0 && block[2] < blocks[2] && (to[1] > 0 ? block[1] < blocks[1] : block[1] >= 0)) {
			if (!first && is(solid, block[0], block[1], block[2])) return;
			first = false;
			long[] here = block[1] < 0 || block[1] >= blocks[1] ? null : close[(block[2] * blocks[1] + block[1]) * blocks[0] + block[0]];
			if (here != null) for (int i = 0; i < here.length; i++) found[i] |= here[i];
			int way = next[0] < next[1] ? next[0] < next[2] ? 0 : 2 : next[1] < next[2] ? 1 : 2;
			block[way] += step[way];
			next[way] += more[way];
		}
	}

	byte[] look(double[] low, double[] high, double thinnest, double wide) {
		byte[] seen = new byte[parts.length];
		new SightLines(width, height).look(parts, low, high, thinnest, wide, seen);
		return seen;
	}

	/** Fills a world with land of a kind from 0 to 4. */
	static TestWorld random(Random random, int width, int height, int kind) {
		TestWorld world = new TestWorld(width, height);
		double share = switch (random.nextInt(4)) {
			case 0 -> 0.03;
			case 1 -> 0.3;
			case 2 -> 0.7;
			default -> 0.97;
		};
		int[] size = world.blocks;
		for (int z = 0; z < size[2]; z++) {
			for (int y = 0; y < size[1]; y++) {
				for (int x = 0; x < size[0]; x++) {
					boolean solid = switch (kind) {
						// Blocks here and there.
						case 0 -> random.nextDouble() < share;
						// Hills.
						case 1 -> y < size[1] * (0.4 + 0.2 * Math.sin(x * 0.21) + 0.2 * Math.cos(z * 0.17));
						// Walls with few holes.
						case 2 -> (x % 9 == 4 || y % 11 == 5 || z % 13 == 7) && random.nextDouble() < Math.max(share, 0.9);
						// Caves.
						case 3 -> Math.sin(x * 0.4) + Math.sin(y * 0.5) + Math.sin(z * 0.3) < 1.2;
						// Hills with blocks above them.
						default -> y < 20 + 5 * Math.sin(x * 0.3) * Math.cos(z * 0.2) || random.nextDouble() < 0.01;
					};
					if (solid) world.put(world.solid, x, y, z);
					else if (random.nextDouble() < 0.02) world.put(world.drawn, x, y, z);
				}
			}
		}
		world.finish();
		return world;
	}
}
