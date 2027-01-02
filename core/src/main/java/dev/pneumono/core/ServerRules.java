package dev.pneumono.core;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Features that a server's own published rules do not allow, or that its rules say to treat as not allowed.
 * The client only tells the player about them, see ServerNotice. Read the linked page again before changing a line.
 * An id may belong to a feature that is not in this build.
 */
public final class ServerRules {
	/** The features that are not allowed on every address that ends in the domain. */
	public record Rule(String server, String domain, Set<String> modules) {}

	private static final List<Rule> RULES = List.of(
			// "Allowed Modifications", read 2026-12-29: a HUD may not add information the player would not normally have,
			// and anything that does not clearly fit an allowed kind counts as disallowed. It names auto-sprint as disallowed.
			// Nothing may change the player's perspective either. Auto clicking and macros are named as well (read 2026-12-30).
			// Seeing and playing on while a resource pack loads fits none of the allowed kinds.
			// Neither does stopping an item from being dropped, which nothing on the page names.
			// The same goes for the mods for fights (read 2026-12-31), but not for 3D skins, the time on your own potions and what is in your shulker boxes.
			// https://support.hypixel.net/hc/en-us/articles/6472550754962
			new Rule("Hypixel", "hypixel.net", Set.of("saturation", "fog", "no_fog", "always_sprint", "keep_playing", "freelook", "freecam", "auto_clicker", "anti_drop",
					"crystal_optimizer", "anchor_optimizer", "consumable_optimizer", "shield_fixes", "shield_status", "hitboxes", "totem_counter")),
			// Read 2026-12-29: seeing your own saturation is allowed, seeing further than normal is not listed as allowed.
			// "Auto-movement mods" are not. Freecam and moving the camera while the player does not turn are named as disallowed, and so
			// are "auto/burst clicking buttons or macros" (read 2026-12-30).
			// Seeing more than the normal game while a resource pack loads is not listed either.
			// The same goes for stopping an item from being dropped: what fits no allowed kind should be assumed to be not allowed.
			// And for the mods for fights (read 2026-12-31).
			// https://mcchampionship.com/help/mods
			new Rule("MCC Island", "mccisland.net", Set.of("fog", "no_fog", "always_sprint", "keep_playing", "freelook", "freecam", "auto_clicker", "anti_drop",
					"crystal_optimizer", "anchor_optimizer", "consumable_optimizer", "shield_fixes", "shield_status", "hitboxes", "totem_counter")),
			// Read 2026-12-30: "No Freecam", and nothing about looking around. No auto clickers for hitting mobs, breaking or placing blocks,
			// fishing, spawners or any other farming.
			// Mods that "change how inventory actions work" are not allowed either, which can be read as including anti-drop.
			// "anchor / crystal mods that enhance PVP in a massive way" are named under macros (read 2026-12-31).
			// https://rules.donutsmp.net/
			new Rule("DonutSMP", "donutsmp.net", Set.of("freecam", "auto_clicker", "anti_drop", "crystal_optimizer", "anchor_optimizer")),
			// Read 2026-12-30: "Free Cam" is disallowed, "Free Look Mod" is allowed. No auto clickers and nothing else that clicks for the
			// player or helps with it. It has two domains.
			// "Crystal Optimiser" is disallowed by name (read 2026-12-31).
			// https://support.pika-network.net/articles/modifications
			new Rule("PikaNetwork", "pika-network.net", Set.of("freecam", "auto_clicker", "crystal_optimizer")),
			new Rule("PikaNetwork", "pika.host", Set.of("freecam", "auto_clicker", "crystal_optimizer")));

	private ServerRules() {}

	/** The rule for an address as typed in the server list, or null. */
	public static Rule find(String address) {
		if (address == null) return null;
		String host = host(address);
		for (Rule rule : RULES) if (host.equals(rule.domain) || host.endsWith("." + rule.domain)) return rule;
		return null;
	}

	private static String host(String address) {
		String host = address.strip().toLowerCase(Locale.ROOT);
		int port = host.lastIndexOf(':');
		if (port >= 0) host = host.substring(0, port);
		return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
	}
}
