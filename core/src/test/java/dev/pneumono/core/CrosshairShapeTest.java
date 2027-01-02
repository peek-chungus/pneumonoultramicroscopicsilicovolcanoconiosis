package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CrosshairShapeTest {
	private static final int MIDDLE = 60;

	/** 0 for nothing, 1 for the color, 2 for the outline. Fails where two blocks meet. */
	private static int[][] pixels(List<CrosshairShape.Part> parts) {
		int[][] out = new int[2 * MIDDLE][2 * MIDDLE];
		for (CrosshairShape.Part p : parts) {
			for (int y = p.y1(); y < p.y2(); y++) {
				for (int x = p.x1(); x < p.x2(); x++) {
					assertEquals(0, out[y + MIDDLE][x + MIDDLE], "two blocks at " + x + ", " + y);
					out[y + MIDDLE][x + MIDDLE] = p.outline() ? 2 : 1;
				}
			}
		}
		return out;
	}

	@Test void blocksNeverOverlapAndTheOutlineGoesAllAround() {
		for (CrosshairShape shape : CrosshairShape.values()) {
			for (int size : new int[] {1, 2, 3, 8, 24}) {
				for (int thickness = 1; thickness <= 8; thickness++) {
					for (int gap : new int[] {0, 1, 4, 16}) {
						for (boolean dot : new boolean[] {false, true}) {
							int[][] with = pixels(shape.parts(size, thickness, gap, dot, 1));
							int[][] without = pixels(shape.parts(size, thickness, gap, dot, 0));
							for (int y = 1; y < 2 * MIDDLE - 1; y++) {
								for (int x = 1; x < 2 * MIDDLE - 1; x++) {
									assertEquals(without[y][x] == 1, with[y][x] == 1, "the outline changed the shape");
									if (with[y][x] == 1) assertTrue(with[y - 1][x] != 0 && with[y + 1][x] != 0 && with[y][x - 1] != 0 && with[y][x + 1] != 0, shape + " has a hole in its outline");
								}
							}
						}
					}
				}
			}
		}
	}

	@Test void armsMeetWithoutAGap() {
		for (int thickness = 1; thickness <= 8; thickness++) {
			int[][] cross = pixels(CrosshairShape.CROSS.parts(8, thickness, 0, false, 1));
			int start = MIDDLE - thickness / 2;
			for (int at = start - 8; at < start + thickness + 8; at++) {
				assertEquals(1, cross[MIDDLE][at], "thickness " + thickness);
				assertEquals(1, cross[at][MIDDLE], "thickness " + thickness);
			}
			assertEquals(2, cross[MIDDLE][start - 9]);
			assertEquals(2, cross[MIDDLE][start + thickness + 8]);
		}
	}

	@Test void theOutlineCanBeThicker() {
		int[][] cross = pixels(CrosshairShape.CROSS.parts(8, 2, 4, false, 3));
		int end = MIDDLE + 1 + 4 + 8;
		assertEquals(1, cross[MIDDLE][end - 1]);
		for (int at = end; at < end + 3; at++) assertEquals(2, cross[MIDDLE][at]);
		assertEquals(0, cross[MIDDLE][end + 3]);
	}

	@Test void aGapStaysEmpty() {
		int[][] cross = pixels(CrosshairShape.CROSS.parts(8, 2, 4, false, 1));
		assertEquals(0, cross[MIDDLE][MIDDLE]);
		assertEquals(1, pixels(CrosshairShape.CROSS.parts(8, 2, 4, true, 1))[MIDDLE][MIDDLE]);
		assertEquals(0, pixels(CrosshairShape.T_SHAPE.parts(8, 2, 4, false, 1))[MIDDLE - 8][MIDDLE], "a T has no arm above");
		assertEquals(1, cross[MIDDLE - 8][MIDDLE]);
	}

	@Test void aSimpleCrossIsAFewBlocks() {
		assertEquals(4, CrosshairShape.CROSS.parts(8, 2, 4, false, 0).size());
		assertEquals(1, CrosshairShape.DOT.parts(8, 2, 4, false, 0).size());
	}
}
