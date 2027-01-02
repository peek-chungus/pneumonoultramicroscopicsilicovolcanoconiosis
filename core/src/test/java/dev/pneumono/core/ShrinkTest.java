package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ShrinkTest {
	private static int[] shrink(Shrink shrink, int[]... rows) {
		for (int[] row : rows) shrink.add(row);
		return shrink.result();
	}

	@Test
	void averagesWhatEachDotCovers() {
		assertArrayEquals(new int[] {0xFF010203}, shrink(new Shrink(2, 2, 1, 1), new int[] {0x000000, 0x020406}, new int[] {0x020406, 0x000000}));
	}

	@Test
	void keepsTheShapeAndNeverGrows() {
		Shrink wide = new Shrink(2560, 1440, 500, 500), small = new Shrink(3, 2, 100, 100), flat = new Shrink(5000, 1, 100, 100);
		assertEquals(500, wide.width);
		assertEquals(281, wide.height);
		assertEquals(3, small.width);
		assertEquals(1, flat.height);
		assertArrayEquals(new int[] {0xFF000001, 0xFF000002, 0xFF000003, 0xFF000004, 0xFF000005, 0xFF000006}, shrink(small, new int[] {1, 2, 3}, new int[] {4, 5, 6}));
	}

	@Test
	void onePlainColorStaysTheSameInEverySize() {
		for (int size = 1; size <= 37; size++) {
			Shrink shrink = new Shrink(37, 23, size, size);
			int[] row = new int[37];
			Arrays.fill(row, 0x12FEDC01);
			for (int y = 0; y < 23; y++) shrink.add(row);
			for (int dot : shrink.result()) assertEquals(0xFFFEDC01, dot);
		}
	}
}
