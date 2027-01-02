package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeightMemoryTest {
	private static final int EDGE = 8_388_607;

	private static int height(int x, int z) {
		return Math.floorMod(x * 31 + z, 0xFFFF) - 0x7FFF;
	}

	@Test
	void knowsNothingAtFirst() {
		HeightMemory memory = new HeightMemory();
		for (int x = -HeightMemory.SIZE; x < HeightMemory.SIZE; x++) for (int z = -HeightMemory.SIZE; z < HeightMemory.SIZE; z++) assertEquals(HeightMemory.UNKNOWN, memory.get(x, z));
	}

	@Test
	void keepsPlacesThatAreCloseTogether() {
		for (int from : new int[] {-HeightMemory.SIZE / 2, 5_000_000, -EDGE - 1, EDGE - HeightMemory.SIZE + 1}) {
			HeightMemory memory = new HeightMemory();
			for (int x = 0; x < HeightMemory.SIZE; x++) for (int z = 0; z < HeightMemory.SIZE; z++) memory.put(from + x, from + z, height(x, z));
			for (int x = 0; x < HeightMemory.SIZE; x++) for (int z = 0; z < HeightMemory.SIZE; z++) assertEquals(height(x, z), memory.get(from + x, from + z));
		}
	}

	@Test
	void neverMixesUpPlaces() {
		HeightMemory memory = new HeightMemory();
		Map<Long, Integer> all = new HashMap<>();
		Random random = new Random(3);
		int found = 0;
		for (int n = 0; n < 300_000; n++) {
			int x = random.nextInt(-3, 3) * HeightMemory.SIZE * 1000 + random.nextInt(100), z = random.nextInt(-3, 3) * HeightMemory.SIZE + random.nextInt(100);
			int known = memory.get(x, z);
			if (known != HeightMemory.UNKNOWN) {
				found++;
				assertEquals(all.get((long) x << 32 ^ z & 0xFFFFFFFFL), known);
			}
			int height = random.nextInt(-0x7FFF, 0x8000);
			all.put((long) x << 32 ^ z & 0xFFFFFFFFL, height);
			memory.put(x, z, height);
			assertEquals(height, memory.get(x, z));
		}
		assertTrue(found > 1000);
	}

	@Test
	void leavesOutHeightsThatDontFit() {
		HeightMemory memory = new HeightMemory();
		for (int height : new int[] {-0x7FFF, 0x7FFF, 0, -1}) {
			memory.put(0, 0, height);
			assertEquals(height, memory.get(0, 0));
		}
		for (int height : new int[] {-0x8000, 0x8000, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
			memory.put(-1, -1, height);
			assertEquals(HeightMemory.UNKNOWN, memory.get(-1, -1));
		}
	}

	@Test
	void worksForSeveralThreads() {
		HeightMemory memory = new HeightMemory();
		long wrong = IntStream.range(0, 2_000_000).parallel().filter(n -> {
			// Places in 9 squares that share their room
			int x = n % 3 * HeightMemory.SIZE + n / 9 % 16, z = n / 3 % 3 * HeightMemory.SIZE + n / 150 % 16;
			memory.put(x, z, height(x, z));
			int known = memory.get(x, z);
			return known != height(x, z) && known != HeightMemory.UNKNOWN;
		}).count();
		assertEquals(0, wrong);
	}
}
