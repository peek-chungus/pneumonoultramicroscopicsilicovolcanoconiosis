package dev.pneumono.core;

import java.util.Arrays;

/**
 * Finds out which parts of the world can be in sight from anywhere in a small box around the eyes. All others are behind hills, under the
 * ground or behind walls. It follows beams in all directions, like the light of a torch, and splits them where they get wider than a
 * block. A beam ends where every block that it could go on into is solid. So a part is never left out by mistake, however small the hole
 * is that it can be seen through. Only one thread may use an object of this.
 */
final class SightLines {
	/** The world has three ways: x, y and z. For each, how far the bits of two neighbours are apart in {@link PartBlocks#solid}. */
	private static final int[] SHIFT = {0, 8, 4};
	/** How many beams there are for each side of a cube, along both edges, before any is split. */
	private static final int FIRST = 4;
	/** Blocks. The model of a block may stick out by this much. */
	private static final int STICKS_OUT = 1;

	/** How many parts the world has along each way, and how far two neighbours are apart in the list. */
	private final int[] size, stride;
	private PartBlocks[] parts;
	private byte[] seen;
	private double thinnest, wide;

	/** The way that the beams go, l, and the two ways across, a and b: number of blocks, and as in {@link #SHIFT} and {@link #stride}. */
	private int way, sizeL, sizeA, sizeB, shiftL, shiftA, shiftB, strideL, strideA, strideB;
	/** Whether they go to lower numbers. Then everything is mirrored along l. */
	private boolean back;
	/** The box around the eyes. */
	private double lowL, highL, lowA, highA, lowB, highB;

	/**
	 * @param width how many parts the world has along x and along z
	 * @param height how many it has along y
	 */
	SightLines(int width, int height) {
		size = new int[] {width, height, width};
		stride = new int[] {1, width, width * height};
	}

	/**
	 * Looks around. All places count in blocks from the lowest corner of the world.
	 *
	 * @param parts what is in the world: first along x, then along y, then along z. One that is null can be looked through and has nothing to see.
	 * @param low the lowest corner of the box that the eyes are in
	 * @param high its highest corner
	 * @param thinnest beams are not split below this slope from one side to the other
	 * @param wide beams are split where the slope makes them wider than this many blocks
	 * @param seen gets a 1 for each part that has something in sight, and a 0 for all others
	 */
	void look(PartBlocks[] parts, double[] low, double[] high, double thinnest, double wide, byte[] seen) {
		this.parts = parts;
		this.seen = seen;
		this.thinnest = thinnest;
		this.wide = wide;
		Arrays.fill(seen, (byte) 0);
		for (way = 0; way < 3; way++) {
			// The same order as in the lines of PartBlocks.
			int a = way == 1 ? 2 : 1, b = way == 0 ? 2 : 0;
			sizeL = size[way] << 4;
			sizeA = size[a] << 4;
			sizeB = size[b] << 4;
			shiftL = SHIFT[way];
			shiftA = SHIFT[a];
			shiftB = SHIFT[b];
			strideL = stride[way];
			strideA = stride[a];
			strideB = stride[b];
			lowA = low[a];
			highA = high[a];
			lowB = low[b];
			highB = high[b];
			for (int turn = 0; turn < 2; turn++) {
				back = turn == 1;
				lowL = back ? sizeL - high[way] : low[way];
				highL = back ? sizeL - low[way] : high[way];
				double step = 2.0 / FIRST;
				for (int i = 0; i < FIRST; i++) for (int j = 0; j < FIRST; j++) follow(floor(lowL), i * step - 1, (i + 1) * step - 1, j * step - 1, (j + 1) * step - 1);
			}
		}
		seeAround(low, high);
		this.parts = null;
		this.seen = null;
	}

	/** What a block right behind the eyes sticks out with can be in front of them. So everything close by is in sight. */
	private void seeAround(double[] low, double[] high) {
		int[] from = new int[3], to = new int[3];
		for (int i = 0; i < 3; i++) {
			from[i] = Math.max(0, floor(low[i]) - STICKS_OUT - 1 >> 4);
			to[i] = Math.min(size[i] - 1, floor(high[i]) + STICKS_OUT + 1 >> 4);
		}
		for (int z = from[2]; z <= to[2]; z++) for (int y = from[1]; y <= to[1]; y++) for (int x = from[0]; x <= to[0]; x++) seen[(z * size[1] + y) * size[0] + x] = 1;
	}

	/** Follows a beam from this layer of blocks on. For each block along l, it goes between a0 and a1 along a, and between b0 and b1 along b. */
	private void follow(int layer, double a0, double a1, double b0, double b1) {
		if (layer < 0) layer = 0;
		while (layer < sizeL) {
			// How far the beam has come, at least at the start and at most at the end of what is looked at. First that is the rest of these parts.
			double near = Math.max(0, layer - highL);
			int end = (layer | 15) + 1;
			double far = end - lowL;
			int fromA = floor(lowA + Math.min(a0 * near, a0 * far)), toA = floor(highA + Math.max(a1 * near, a1 * far));
			int fromB = floor(lowB + Math.min(b0 * near, b0 * far)), toB = floor(highB + Math.max(b1 * near, b1 * far));
			if (toA < 0 && a1 <= 0 || fromA >= sizeA && a0 >= 0 || toB < 0 && b1 <= 0 || fromB >= sizeB && b0 >= 0) return; // It has left the world.
			int inPart = back ? 15 - (layer & 15) : layer & 15, first = (back ? (sizeL >> 4) - 1 - (layer >> 4) : layer >> 4) * strideL;
			if (!meets(first, false, way << 2, fromA, toA, fromB, toB)) {
				see(first, near, far, a0, a1, b0, b1);
				layer = end;
				continue;
			}
			// Then a quarter of the parts.
			end = (layer | 3) + 1;
			far = end - lowL;
			fromA = floor(lowA + Math.min(a0 * near, a0 * far));
			toA = floor(highA + Math.max(a1 * near, a1 * far));
			fromB = floor(lowB + Math.min(b0 * near, b0 * far));
			toB = floor(highB + Math.max(b1 * near, b1 * far));
			if (!meets(first, true, way << 4 | inPart >> 2 << 2, fromA, toA, fromB, toB)) {
				see(first, near, far, a0, a1, b0, b1);
				layer = end;
				continue;
			}
			// Then each layer. What counts is where the beam comes in, and never a layer that the eyes may be in.
			double start = near;
			for (; layer < end; layer++) {
				near = layer - highL;
				if (near < 0) continue;
				far = layer - lowL;
				fromA = floor(lowA + Math.min(a0 * near, a0 * far));
				toA = floor(highA + Math.max(a1 * near, a1 * far));
				fromB = floor(lowB + Math.min(b0 * near, b0 * far));
				toB = floor(highB + Math.max(b1 * near, b1 * far));
				int along = (back ? 15 - (layer & 15) : layer & 15) << shiftL;
				boolean open = fromA < 0 || toA >= sizeA || fromB < 0 || toB >= sizeB, solid = false;
				for (int a = Math.max(0, fromA), lastA = Math.min(sizeA - 1, toA); a <= lastA; a++) {
					for (int b = Math.max(0, fromB), lastB = Math.min(sizeB - 1, toB); b <= lastB; b++) {
						PartBlocks part = parts[first + (a >> 4) * strideA + (b >> 4) * strideB];
						if (part != null && part.isSolid(along | (a & 15) << shiftA | (b & 15) << shiftB)) solid = true;
						else open = true;
					}
				}
				boolean split = open && solid && a1 - a0 > thinnest && (a1 - a0) * far > wide;
				if (open && !split) continue;
				see(first, start, far, a0, a1, b0, b1);
				if (split) {
					double a = (a0 + a1) / 2, b = (b0 + b1) / 2;
					follow(layer, a0, a, b0, b);
					follow(layer, a0, a, b, b1);
					follow(layer, a, a1, b0, b);
					follow(layer, a, a1, b, b1);
				}
				return;
			}
			see(first, start, end - lowL, a0, a1, b0, b1);
		}
	}

	/** Whether any of these lines of blocks along l has a solid one. */
	private boolean meets(int first, boolean quarter, int at, int fromA, int toA, int fromB, int toB) {
		for (int a = Math.max(0, fromA >> 4), lastA = Math.min((sizeA >> 4) - 1, toA >> 4); a <= lastA; a++) {
			for (int b = Math.max(0, fromB >> 4), lastB = Math.min((sizeB >> 4) - 1, toB >> 4); b <= lastB; b++) {
				PartBlocks part = parts[first + a * strideA + b * strideB];
				if (part != null && part.solid != null && any(quarter ? part.solidQuarters : part.solidLines, at, fromA - (a << 4), toA - (a << 4), fromB - (b << 4), toB - (b << 4))) return true;
			}
		}
		return false;
	}

	/** Writes down the parts in which the beam comes across something that is drawn. */
	private void see(int first, double near, double far, double a0, double a1, double b0, double b1) {
		near = Math.max(0, near - STICKS_OUT);
		far += STICKS_OUT;
		int fromA = floor(lowA + Math.min(a0 * near, a0 * far)) - STICKS_OUT, toA = floor(highA + Math.max(a1 * near, a1 * far)) + STICKS_OUT;
		int fromB = floor(lowB + Math.min(b0 * near, b0 * far)) - STICKS_OUT, toB = floor(highB + Math.max(b1 * near, b1 * far)) + STICKS_OUT;
		for (int a = Math.max(0, fromA >> 4), lastA = Math.min((sizeA >> 4) - 1, toA >> 4); a <= lastA; a++) {
			for (int b = Math.max(0, fromB >> 4), lastB = Math.min((sizeB >> 4) - 1, toB >> 4); b <= lastB; b++) {
				int at = first + a * strideA + b * strideB;
				if (seen[at] == 0 && parts[at] != null && any(parts[at].drawnLines, way << 2, fromA - (a << 4), toA - (a << 4), fromB - (b << 4), toB - (b << 4))) seen[at] = 1;
			}
		}
	}

	private static boolean any(long[] lines, int at, int fromA, int toA, int fromB, int toB) {
		long row = 0xffffL >>> 15 - Math.min(toB, 15) & 0xffffL << Math.max(fromB, 0);
		for (int a = Math.max(fromA, 0), last = Math.min(toA, 15); a <= last; a++) if ((lines[at + (a >> 2)] >>> (a << 4) & row) != 0) return true;
		return false;
	}

	private static int floor(double place) {
		int whole = (int) place;
		return place < whole ? whole - 1 : whole;
	}
}
