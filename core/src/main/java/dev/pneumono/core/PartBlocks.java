package dev.pneumono.core;

import java.util.Arrays;

/** The blocks of one part of the world, 16 in each direction, in the way that {@link SightLines} needs them. Never changes. */
public final class PartBlocks {
	private static final long[] ALL_SOLID = full(64), ALL_LINES = full(12), ALL_QUARTERS = full(48), NOTHING = new long[64], NO_LINES = new long[12];

	/** Which part it is: its lowest corner, divided by 16. */
	final int x, y, z;
	/** One bit for each solid block: 16 of them along x, then along z, then along y. Null without any. */
	final long[] solid;
	/** For each of the ways x, y and z, which of the 256 lines of blocks along it have anything that is drawn. Four longs for each way. */
	final long[] drawnLines;
	/** The same for solid blocks. Null without any. */
	final long[] solidLines;
	/** And the same for each quarter of those lines. Four longs for each quarter, 16 for each way. */
	final long[] solidQuarters;

	private PartBlocks(int x, int y, int z, long[] solid, long[] drawnLines, long[] solidLines, long[] solidQuarters) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.solid = solid;
		this.drawnLines = drawnLines;
		this.solidLines = solidLines;
		this.solidQuarters = solidQuarters;
	}

	/**
	 * Both lists have 64 longs with one bit for each block, in the order of {@link #bit}, or are null without any. They must not be
	 * changed any more.
	 *
	 * @param x which part it is, like {@code y} and {@code z}: its lowest corner, divided by 16
	 * @param solid blocks that nobody can look through
	 * @param drawn all other blocks that can be seen
	 */
	public static PartBlocks of(int x, int y, int z, long[] solid, long[] drawn) {
		if (solid == null && drawn == null) return new PartBlocks(x, y, z, null, NO_LINES, null, null);
		if (solid == null) solid = NOTHING;
		if (drawn == null) drawn = NOTHING;
		// Under the ground, many parts have nothing but stone.
		if (Arrays.equals(solid, ALL_SOLID)) return new PartBlocks(x, y, z, ALL_SOLID, ALL_LINES, ALL_LINES, ALL_QUARTERS);
		long[] solidLines = new long[12], quarters = new long[48], drawnLines = new long[12];
		boolean any = false;
		for (int b = 0; b < 16; b++) {
			for (int c = 0; c < 16; c++) {
				long row = row(solid, b, c);
				if (row != 0) {
					any = true;
					add(solidLines, b, c, row);
					int alongX = b << 4 | c;
					for (int quarter = 0; quarter < 4; quarter++) {
						if ((row >> (quarter << 2) & 15) != 0) quarters[quarter << 2 | alongX >> 6] |= 1L << alongX;
					}
					quarters[16 | b >> 2 << 2 | c >> 2] |= row << (c << 4);
					quarters[32 | c >> 2 << 2 | b >> 2] |= row << (b << 4);
				}
				row |= row(drawn, b, c);
				if (row != 0) add(drawnLines, b, c, row);
			}
		}
		return any ? new PartBlocks(x, y, z, solid, drawnLines, solidLines, quarters) : new PartBlocks(x, y, z, null, drawnLines, null, null);
	}

	/** Which bit a block has. Only the lowest four bits of each number count. */
	public static int bit(int x, int y, int z) {
		return (y & 15) << 8 | (z & 15) << 4 | x & 15;
	}

	private static long row(long[] blocks, int y, int z) {
		return blocks[y << 2 | z >> 2] >>> (z << 4) & 0xffff;
	}

	/** A line along x is found by y and z, one along y by z and x, and one along z by y and x. */
	private static void add(long[] lines, int y, int z, long row) {
		int alongX = y << 4 | z;
		lines[alongX >> 6] |= 1L << alongX;
		lines[4 | z >> 2] |= row << (z << 4);
		lines[8 | y >> 2] |= row << (y << 4);
	}

	private static long[] full(int size) {
		long[] all = new long[size];
		Arrays.fill(all, -1);
		return all;
	}

	/** The same part, but as if you could look through all of its blocks. */
	PartBlocks clear() {
		return solid == null ? this : new PartBlocks(x, y, z, null, drawnLines, null, null);
	}

	boolean isAt(int x, int y, int z) {
		return x == this.x && y == this.y && z == this.z;
	}

	boolean isSolid(int bit) {
		return solid != null && (solid[bit >> 6] >>> bit & 1) != 0;
	}

	boolean same(PartBlocks other) {
		return isAt(other.x, other.y, other.z) && Arrays.equals(solid, other.solid) && Arrays.equals(drawnLines, other.drawnLines);
	}

	/** Whether a block that is solid here is not solid after this change. */
	boolean opens(PartBlocks after) {
		if (solid == null || after == this) return false;
		if (after == null || after.solid == null) return true;
		for (int i = 0; i < solid.length; i++) if ((solid[i] & ~after.solid[i]) != 0) return true;
		return false;
	}

	/** Whether there is anything to see after this change where nothing was before. */
	boolean shows(PartBlocks after) {
		for (int i = 0; i < drawnLines.length; i++) if ((after.drawnLines[i] & ~drawnLines[i]) != 0) return true;
		return false;
	}
}
