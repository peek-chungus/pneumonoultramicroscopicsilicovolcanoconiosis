package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

class ClickTimerTest {
	private final Random random = new Random(1);

	/** The ticks between one click and the next. */
	private List<Integer> pauses(double seconds, double spread, int ticks) {
		ClickTimer timer = new ClickTimer();
		List<Integer> pauses = new ArrayList<>();
		int last = -1;
		for (int i = 0; i < ticks; i++) {
			if (!timer.tick(true, seconds, spread, random)) continue;
			if (last < 0) assertEquals(0, i, "the first click comes at once");
			else pauses.add(i - last);
			last = i;
		}
		return pauses;
	}

	@Test void clicksAsOftenAsItIsSet() {
		assertEquals(List.of(10, 10, 10), pauses(0.5, 0, 31));
		assertEquals(List.of(13, 13), pauses(0.65, 0, 27));
		assertEquals(List.of(1, 1, 1), pauses(0.05, 0, 4));
	}

	@Test void aRandomPauseCanBeAnyInItsRangeAndNoOther() {
		assertEquals(new TreeSet<>(List.of(6, 7, 8, 9, 10, 11, 12, 13, 14)), new TreeSet<>(pauses(0.5, 0.2, 5000)));
		// Never more than one click per tick, however far the range goes.
		assertEquals(new TreeSet<>(List.of(1, 2, 3, 4, 5, 6)), new TreeSet<>(pauses(0.1, 0.2, 5000)));
	}

	@Test void aClickThatIsDueWaitsAndIsNotMadeUpForLater() {
		ClickTimer timer = new ClickTimer();
		assertTrue(timer.tick(true, 0.1, 0, random));
		for (int i = 0; i < 50; i++) assertFalse(timer.tick(false, 0.1, 0, random));
		assertTrue(timer.tick(true, 0.1, 0, random));
		assertFalse(timer.tick(true, 0.1, 0, random));
		assertTrue(timer.tick(true, 0.1, 0, random));
	}
}
