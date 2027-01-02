package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServerRulesTest {
	@Test void findsAServerHoweverItsAddressIsTyped() {
		for (String address : new String[] {"mc.hypixel.net", "hypixel.net", " MC.Hypixel.NET ", "mc.hypixel.net:25565", "mc.hypixel.net."}) {
			assertEquals("Hypixel", ServerRules.find(address).server(), address);
		}
		assertEquals("MCC Island", ServerRules.find("play.mccisland.net").server());
	}

	@Test void knowsWhoForbidsAutoClickers() {
		for (String address : new String[] {"mc.hypixel.net", "play.mccisland.net", "donutsmp.net", "play.pika-network.net", "mp.pika.host"}) {
			assertTrue(ServerRules.find(address).modules().contains("auto_clicker"), address);
		}
		assertEquals("PikaNetwork", ServerRules.find("mp.pika.host").server());
	}

	@Test void noAntiDropWhereTheRulesDoNotCoverIt() {
		for (String address : new String[] {"mc.hypixel.net", "play.mccisland.net", "donutsmp.net"}) assertTrue(ServerRules.find(address).modules().contains("anti_drop"), address);
		assertFalse(ServerRules.find("mp.pika.host").modules().contains("anti_drop"));
	}

	@Test void leavesOtherServersAlone() {
		for (String address : new String[] {null, "", "localhost", "127.0.0.1:25565", "[::1]:25565", "nothypixel.net", "hypixel.net.example.com"}) {
			assertNull(ServerRules.find(address), address);
		}
	}

	@Test void knowsWhoForbidsAFreeCamera() {
		for (String address : new String[] {"mc.hypixel.net", "play.mccisland.net", "donutsmp.net", "play.pika-network.net", "mp.pika.host"}) {
			assertTrue(ServerRules.find(address).modules().contains("freecam"), address);
		}
		assertTrue(ServerRules.find("mc.hypixel.net").modules().contains("freelook"));
		assertFalse(ServerRules.find("play.pika-network.net").modules().contains("freelook"));
	}

	@Test void knowsWhoForbidsPlayingOnWhileAPackLoads() {
		for (String address : new String[] {"mc.hypixel.net", "play.mccisland.net"}) {
			assertTrue(ServerRules.find(address).modules().contains("keep_playing"), address);
		}
	}
}
