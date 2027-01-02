package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ShrinkClearTest {
	@Test
	void keepsOneColorInAnySize() {
		int[] pixels = new int[66 * 61];
		Arrays.fill(pixels, 0xC0102030);
		for (int width : new int[] {66, 40, 17, 1}) {
			int[] small = ShrinkClear.to(pixels, 66, 61, width, width);
			assertEquals(width * width, small.length);
			for (int color : small) assertEquals(0xC0102030, color);
		}
	}

	@Test
	void sameSizeChangesNothing() {
		int[] pixels = {0xFF102030, 0x80FF0000, 0xFFFFFFFF, 0xFF000000, 0x40123456, 0xFF00FF00};
		assertArrayEquals(pixels, ShrinkClear.to(pixels, 3, 2, 3, 2));
	}

	@Test
	void whatIsInvisibleGivesNoColor() {
		int[] pixels = {0xFFFF8000, 0x00FFFFFF, 0x000000FF, 0xFFFF8000};
		assertArrayEquals(new int[] {0x80FF8000}, ShrinkClear.to(pixels, 2, 2, 1, 1));
	}
}
