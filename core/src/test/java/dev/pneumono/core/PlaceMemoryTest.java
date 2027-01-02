package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PlaceMemoryTest {
	private final PlaceMemory memory = new PlaceMemory(4);

	@Test void remembersUntilItIsToldToForget() {
		assertEquals(PlaceMemory.UNKNOWN, memory.get(0));
		memory.put(0, 0);
		memory.put(-7, 15);
		assertEquals(0, memory.get(0));
		assertEquals(15, memory.get(-7));
		memory.forget(0);
		assertEquals(PlaceMemory.UNKNOWN, memory.get(0));
		assertEquals(15, memory.get(-7));
		memory.forgetAll();
		assertEquals(PlaceMemory.UNKNOWN, memory.get(-7));
	}

	/** Compared with a map that never runs out of room: it may forget, but it may never be wrong. */
	@Test void isNeverWrong() {
		Random random = new Random(1);
		Map<Long, Integer> all = new HashMap<>();
		int known = 0;
		for (int i = 0; i < 200_000; i++) {
			long place = random.nextInt(40) * 0x4000001000L - 9;
			switch (random.nextInt(20)) {
				case 0 -> {
					memory.forgetAll();
					all.clear();
				}
				case 1, 2, 3 -> {
					memory.forget(place);
					all.remove(place);
				}
				case 4, 5, 6, 7, 8 -> {
					int number = random.nextInt(100);
					memory.put(place, number);
					all.put(place, number);
					assertEquals(number, memory.get(place));
				}
				default -> {
					int number = memory.get(place);
					if (number == PlaceMemory.UNKNOWN) continue;
					known++;
					assertEquals(all.get(place), number);
				}
			}
		}
		assertTrue(known > 5_000, known + " remembered");
	}

	@Test void placesNextToEachOtherHaveRoom() {
		PlaceMemory big = new PlaceMemory(12);
		// The way the game writes a place as one number: 26 bits for x, 26 for z, 12 for y.
		for (int pass = 0; pass < 2; pass++) {
			int kept = 0;
			for (int x = 0; x < 8; x++) for (int y = 0; y < 8; y++) for (int z = 0; z < 8; z++) {
				long place = (long) x << 38 | (long) z << 12 | y;
				if (pass == 0) big.put(place, x + y + z);
				else if (big.get(place) == x + y + z) kept++;
			}
			if (pass == 1) assertTrue(kept > 400, kept + " of 512 kept");
		}
	}
}
