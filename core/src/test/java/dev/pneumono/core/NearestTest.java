package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NearestTest {
	@Test
	void findsTheSameAsLookingAtEveryBox() {
		Random random = new Random(1);
		int clear = 0, unclear = 0;
		for (int round = 0; round < 300; round++) {
			// With small numbers, it happens a lot that two boxes are just as near.
			int size = random.nextBoolean() ? 5 : 10_000, answers = random.nextInt(1, 30);
			List<Nearest.Box> boxes = new ArrayList<>();
			for (int n = random.nextInt(1, 400); n > 0; n--) {
				long[] low = new long[Nearest.DIRECTIONS], high = new long[Nearest.DIRECTIONS];
				for (int i = 0; i < low.length; i++) {
					// Depths are mostly the same few
					boolean one = i == Nearest.DEPTH && random.nextInt(4) > 0;
					low[i] = one ? random.nextInt(2) * size : random.nextInt(-size, size);
					// Minecraft 26.4.1 has boxes that end one before they start.
					high[i] = low[i] + (one ? 0 : random.nextInt(size)) - round % 2;
				}
				boxes.add(new Nearest.Box(low, high, random.nextInt(3) == 0 ? random.nextInt(size) : 0, random.nextInt(answers)));
			}
			Nearest nearest = new Nearest(boxes);
			for (int place = 0; place < 10; place++) {
				long[] from = new long[Nearest.DIRECTIONS], to = new long[Nearest.DIRECTIONS];
				for (int i = 0; i < from.length; i++) {
					from[i] = random.nextInt(-2 * size, 2 * size);
					to[i] = from[i] + random.nextInt(size);
				}
				Nearest.Some some = nearest.near(from, to);
				for (int column = 0; column < 5; column++) {
					long[] point = new long[Nearest.DIRECTIONS];
					for (int i = 0; i < point.length; i++) point[i] = random.nextLong(from[i], to[i] + 1);
					some.column(point);
					for (int n = 0; n < 5; n++) {
						point[Nearest.DEPTH] = random.nextLong(from[Nearest.DEPTH], to[Nearest.DEPTH] + 1);
						Set<Integer> expected = nearest(boxes, point);
						assertEquals(expected.size() == 1 ? expected.iterator().next() : Nearest.UNCLEAR, some.at(point[Nearest.DEPTH]));
						if (expected.size() == 1) clear++;
						else unclear++;
					}
				}
			}
		}
		assertTrue(clear > 1000 && unclear > 1000, clear + " " + unclear);
	}

	private static Set<Integer> nearest(List<Nearest.Box> boxes, long[] point) {
		Set<Integer> answers = new HashSet<>();
		long least = Long.MAX_VALUE;
		for (Nearest.Box box : boxes) {
			long distance = box.handicap() * box.handicap();
			for (int i = 0; i < point.length; i++) {
				long outside = Math.max(0, Math.max(box.low()[i] - point[i], point[i] - box.high()[i]));
				distance += outside * outside;
			}
			if (distance < least) answers.clear();
			if (distance <= least) answers.add(box.answer());
			least = Math.min(least, distance);
		}
		return answers;
	}
}
