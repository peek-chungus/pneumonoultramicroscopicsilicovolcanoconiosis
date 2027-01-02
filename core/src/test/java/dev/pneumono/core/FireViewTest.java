package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FireViewTest {
	private static final double WIDE = 16 / 9.0;

	@Test void theTwoPicturesMirrorEachOther() {
		for (double u = 0; u <= 1; u += 0.1) {
			assertEquals(1, FireView.x(true, u, WIDE) + FireView.x(false, 1 - u, WIDE), 1e-9);
			assertEquals(FireView.y(true, u, 0, 0.2), FireView.y(false, 1 - u, 0, 0.2), 1e-9);
		}
		assertTrue(FireView.x(false, 0, WIDE) < 0.01 && FireView.x(true, 1, WIDE) > 0.99, "both together fill the screen");
	}

	/** Worked out by hand from the numbers in the game. */
	@Test void withoutTheFeatureItReachesHighUp() {
		assertEquals(0.147, FireView.y(true, 1, 0, 0), 0.005);
		assertEquals(0.254, FireView.y(true, 0, 0, 0), 0.005);
	}

	@Test void lowerIsLower() {
		for (double u = 0; u <= 1; u += 0.25) {
			double before = 0;
			for (double drop = 0; drop <= 0.5; drop += 0.05) {
				double top = FireView.y(false, u, 0, drop);
				assertTrue(top > before);
				before = top;
			}
			assertTrue(before > 0.8, "nearly gone: " + before);
		}
	}
}
