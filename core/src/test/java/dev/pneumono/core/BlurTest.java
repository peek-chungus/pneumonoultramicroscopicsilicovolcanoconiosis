package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlurTest {
	@Test
	void keepsOneColorAndGoesTowardAnother() {
		int[] pixels = new int[64 * 32];
		// Opacity, blue, green and red.
		Arrays.fill(pixels, 0xFF102030);
		int[] same = Blur.of(pixels, 64, 32, 4, 2, 0xFF000000, 0);
		assertEquals(16 * 8, same.length);
		for (int color : same) assertEquals(0xFF102030, color);
		// The other color has red first.
		for (int color : Blur.of(pixels, 64, 32, 4, 2, 0xFF302010, 1)) assertEquals(0xFF102030, color);
		for (int color : Blur.of(pixels, 64, 32, 4, 2, 0xFF000000, 0.5F)) assertEquals(0xFF081018, color);
	}

	@Test
	void spreadsLightWithoutLosingAny() {
		int[] pixels = new int[60 * 60];
		Arrays.fill(pixels, 0xFF000000);
		for (int y = 28; y < 32; y++) for (int x = 28; x < 32; x++) pixels[y * 60 + x] = 0xFFFFFFFF;
		int[] blurred = Blur.of(pixels, 60, 60, 2, 1, 0, 0);
		int sum = 0, brightest = 0;
		for (int color : blurred) {
			sum += color & 255;
			brightest = Math.max(brightest, color & 255);
			assertEquals(color & 255, color >> 16 & 255);
		}
		assertEquals(4 * 255, sum, 25);
		assertTrue(brightest < 128, "still sharp: " + brightest);
		assertEquals(blurred[14 * 30 + 12], blurred[14 * 30 + 17], "it is not the same on both sides");
	}
}
