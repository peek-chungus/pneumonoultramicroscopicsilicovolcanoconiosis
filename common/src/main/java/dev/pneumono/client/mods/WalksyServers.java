package dev.pneumono.client.mods;

import net.minecraft.client.Minecraft;

import java.util.Map;

/**
 * Two of Walksy's mods can be switched off by servers, and the library that they share tells servers about both. Here a server hears of
 * the library while one of them is on, and gets the names of only those that are on.
 */
public final class WalksyServers {
	private static final Map<String, OtherMod> MODS = Map.of("consumableoptimizer", PackMods.FOOD, "shieldstatus", PackMods.SHIELDS);
	public static final AnnouncedMod LIBRARY = new AnnouncedMod();
	/** Sends the names once more to a server that asked for them already. */
	public static Runnable namesAgain = () -> {};

	private WalksyServers() {}

	/** Whether our tiles decide about this mod. */
	public static boolean ours(String mod) {
		return MODS.containsKey(mod);
	}

	public static boolean off(String mod) {
		return ours(mod) && MODS.get(mod).off();
	}

	static void switched(Minecraft mc) {
		boolean on = MODS.values().stream().anyMatch(OtherMod::on);
		LIBRARY.set(on);
		if (on && AnnouncedMod.onServer(mc)) namesAgain.run();
	}
}
