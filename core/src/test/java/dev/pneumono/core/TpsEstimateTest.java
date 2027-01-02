package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TpsEstimateTest {
	private static final long SECOND = 1_000_000_000L, MS = 1_000_000L;
	private final TpsEstimate tps = new TpsEstimate();
	private long now;
	private long age = 5_000_000;

	/** The server says its age every 20 ticks. */
	private void play(double speed, int messages) {
		for (int i = 0; i < messages; i++) {
			now += (long) (20 / speed * SECOND);
			age += 20;
			tps.told(age, now);
		}
	}

	@Test void aServerThatKeepsUpHasTwenty() {
		play(20, 2);
		assertEquals(-1, tps.get(20, now), "too early to tell");
		play(20, 100);
		assertEquals(20, tps.get(20, now));
		assertEquals(20, tps.get(20, now + SECOND));
	}

	@Test void lagShowsAndGoesAwayAgain() {
		play(20, 20);
		play(12, 12);
		assertEquals(12, tps.get(20, now), 0.01);
		play(20, 12);
		assertEquals(20, tps.get(20, now));
	}

	@Test void messagesThatArriveUnevenlyHardlyMatter() {
		Random random = new Random(3);
		for (int i = 1; i < 300; i++) {
			long at = i * SECOND + random.nextInt(60) * MS;
			tps.told(i * 20, at);
			if (i > 12) assertEquals(20, tps.get(20, at), 0.13);
		}
	}

	/** Nothing arrives while the server stands still, so the number has to fall by itself. */
	@Test void aServerThatStandsStillFalls() {
		play(20, 20);
		double before = 20;
		for (int s = 2; s < 30; s++) {
			double next = tps.get(20, now + s * SECOND);
			assertTrue(next < before, s + " s: " + next);
			before = next;
		}
		assertTrue(before < 8);
		assertEquals(-1, tps.get(20, now + 31 * SECOND));
	}

	@Test void anotherServerStartsAgain() {
		play(10, 20);
		age = 300;
		play(20, 1);
		assertEquals(-1, tps.get(20, now));
		play(20, 4);
		assertEquals(20, tps.get(20, now));
		age = 90_000_000;
		play(20, 1);
		assertEquals(-1, tps.get(20, now));
	}

	@Test void aTimeThatStandsStillSaysNothing() {
		for (int i = 0; i < 20; i++) tps.told(6000, i * SECOND);
		assertEquals(-1, tps.get(20, 20 * SECOND));
	}

	@Test void aMessageThatIsRepeatedChangesNothing() {
		play(20, 20);
		tps.told(age, now + MS);
		assertEquals(20, tps.get(20, now));
	}

	/** Servers can be told to tick faster. */
	@Test void moreThanTwentyWorksToo() {
		play(100, 60);
		assertEquals(100, tps.get(100, now), 0.01);
	}
}
