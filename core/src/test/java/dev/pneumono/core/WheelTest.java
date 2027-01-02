package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WheelTest {
	private final Wheel wheel = new Wheel();

	@Test void aNormalWheelMovesOneRowForEachStep() {
		for (int i = 0; i < 5; i++) assertEquals(-1, wheel.turn(-1));
		assertEquals(1, wheel.turn(1));
		assertEquals(3, wheel.turn(3));
	}

	@Test void smallStepsAddUp() {
		for (int round = 0; round < 50; round++) {
			for (int i = 0; i < 9; i++) assertEquals(0, wheel.turn(-0.1));
			assertEquals(-1, wheel.turn(-0.1));
		}
	}

	@Test void aSmallStepBackDoesNothing() {
		assertEquals(-2, wheel.turn(-2.9));
		assertEquals(0, wheel.turn(0.2));
		assertEquals(0, wheel.turn(-0.9));
		wheel.stop();
		assertEquals(0, wheel.turn(-0.2));
	}
}
