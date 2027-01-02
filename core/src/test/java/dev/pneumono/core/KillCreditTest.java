package dev.pneumono.core;

import dev.pneumono.core.KillCredit.By;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KillCreditTest {
	private final KillCredit credit = new KillCredit();

	@Test
	void theLastHitCounts() {
		credit.hurt(1, "Bob", By.ME, 0);
		assertTrue(credit.died(1, 5_000));
		assertFalse(credit.died(1, 5_001), "only once");
		credit.hurt(1, "Bob", By.ME, 10_000);
		credit.hurt(1, "Bob", By.NOBODY, 11_000);
		assertTrue(credit.died(1, 12_000), "fell after my hit");
		credit.hurt(1, "Bob", By.ME, 20_000);
		assertFalse(credit.died(1, 25_001), "too long ago");
	}

	@Test
	void somebodyElsesKill() {
		credit.hurt(1, "Bob", By.ME, 0);
		credit.hurt(1, "Bob", By.OTHER_PLAYER, 10);
		assertFalse(credit.died(1, 20));
		assertFalse(credit.died(2, 20), "never touched");
		credit.hit(3, "Carl", 30);
		credit.hurt(3, "Carl", By.NOBODY, 40);
		assertFalse(credit.died(3, 50), "the server does not say who it was");
		credit.hurt(4, "Dora", By.ME, 50);
		credit.newWorld();
		assertFalse(credit.died(4, 60));
	}

	private int line(String text) {
		KillCredit fresh = new KillCredit();
		fresh.hit(1, "Bob", 0);
		fresh.hit(2, "Bob_2", 0);
		return fresh.lineAbout(text, "Alice", 1_000);
	}

	@Test
	void linesAboutKills() {
		for (String text : new String[] {"Bob was slain by Alice", "Bob was slain by Alice using [Sharp Sword]", "Bob was killed by Alice. FINAL KILL!", "[VIP] Bob was shot by [MVP+] Alice", "☠ Bob was knocked into the void by Alice.",
				"Bob hit the ground too hard and died by Alice", "You killed Bob", "You eliminated [VIP] Bob!", "Bob_2 was slain by Alice", "Bob was blown up by Alice"}) assertTrue(line(text) > 0, text);
		for (String text : new String[] {"Bob was slain by Carl", "Bob was slain by Alice2", "Bob was killed by Carl, assisted by Alice", "Bob: I was killed by Alice", "<Bob> Carl was killed by Alice", "Carl: Bob was killed by Alice",
				"Bob » was killed by Alice", "Bob was challenged by Alice", "Carl was slain by Alice", "Bobby was slain by Alice", "You killed Carl", "You hit Bob", "Bob left the game", "Alice was slain by Bob", "", "[", "Bob", "Bob by Alice"})
			assertEquals(KillCredit.NOTHING, line(text), text);
	}

	@Test
	void bothWaysAreOneKill() {
		credit.hurt(1, "Bob", By.ME, 0);
		assertTrue(credit.died(1, 100));
		credit.hit(1, "Bob", 110);
		assertEquals(KillCredit.NOTHING, credit.lineAbout("Bob was slain by Alice", "Alice", 120));
		credit.hurt(2, "Carl", By.ME, 0);
		assertEquals(2, credit.lineAbout("Carl was slain by Alice", "Alice", 100));
		assertFalse(credit.died(2, 110));
	}

	@Test
	void ownDeaths() {
		assertEquals(KillCredit.NOTHING, credit.lineAbout("Alice was slain by Bob", "Alice", 0), "not in a fight");
		credit.ownHurt(0);
		assertEquals(KillCredit.NOTHING, credit.lineAbout("Alice: I died", "Alice", 50));
		assertEquals(KillCredit.MY_DEATH, credit.lineAbout("Alice was slain by Bob", "Alice", 100));
		assertFalse(credit.ownDeath(110));
		assertTrue(credit.ownDeath(5_000));
	}
}
