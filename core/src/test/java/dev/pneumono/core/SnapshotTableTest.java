package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SnapshotTableTest {
	private static long part(int x, int y, int z) {
		return (x & 0x3FFFFFL) << 42 | (z & 0x3FFFFFL) << 20 | y & 0xFFFFFL;
	}

	private static void same(Map<Long, Integer> right, SnapshotTable<Integer> table) {
		assertEquals(right.size(), table.size());
		right.forEach((key, value) -> assertEquals(value, table.get(key)));
		Map<Long, Integer> all = new HashMap<>();
		table.forEach((key, value) -> assertNull(all.put(key, value)));
		assertEquals(right, all);
	}

	/** Does the same with a table of Java and with ours, on both sides of zero, and keeps copies that must never change. */
	@Test
	void doesWhatAnOrdinaryTableDoes() {
		Random random = new Random(7);
		Map<Long, Integer> right = new HashMap<>();
		SnapshotTable<Integer> table = new SnapshotTable<>();
		List<Map<Long, Integer>> rightCopies = new ArrayList<>();
		List<SnapshotTable<Integer>> copies = new ArrayList<>();
		for (int i = 0; i < 200_000; i++) {
			// Walks away from zero, so that blocks run empty behind it.
			int middle = i / 2000 - 50;
			long key = part(middle + random.nextInt(24) - 12, random.nextInt(26) - 5, random.nextInt(24) - 12);
			if (random.nextInt(5) < 2) assertEquals(right.put(key, i), table.put(key, i));
			else assertEquals(right.remove(key), table.remove(key));
			assertEquals(right.get(key), table.get(key));
			if (i % 10_000 == 0) {
				rightCopies.add(new HashMap<>(right));
				copies.add(table.copy());
			}
		}
		same(right, table);
		for (int i = 0; i < copies.size(); i++) same(rightCopies.get(i), copies.get(i));
	}

	@Test
	void aCopyCanChangeToo() {
		SnapshotTable<Integer> first = new SnapshotTable<>();
		first.put(part(1, 2, 3), 1);
		first.put(part(1, 3, 3), 2);
		SnapshotTable<Integer> second = first.copy();
		second.put(part(1, 2, 3), 5);
		first.remove(part(1, 3, 3));
		assertEquals(1, first.get(part(1, 2, 3)));
		assertNull(first.get(part(1, 3, 3)));
		assertEquals(5, second.get(part(1, 2, 3)));
		assertEquals(2, second.get(part(1, 3, 3)));
	}

	@Test
	void anyNumberWorks() {
		Random random = new Random(3);
		Map<Long, Integer> right = new HashMap<>();
		SnapshotTable<Integer> table = new SnapshotTable<>();
		for (long key : new long[] {0, -1, Long.MIN_VALUE, Long.MAX_VALUE}) assertEquals(right.put(key, 9), table.put(key, 9));
		for (int i = 0; i < 5000; i++) {
			long key = random.nextLong();
			assertEquals(right.put(key, i), table.put(key, i));
		}
		same(right, table);
		for (long key : List.copyOf(right.keySet())) assertEquals(right.remove(key), table.remove(key));
		same(right, table);
		table.put(1, 1);
		table.clear();
		same(Map.of(), table);
	}
}
