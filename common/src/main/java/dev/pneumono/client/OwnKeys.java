package dev.pneumono.client;

import dev.pneumono.client.mods.PackMods;
import dev.pneumono.core.Module;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.util.Map;

/** The menu starts out on Right Shift. Some players sneak with that, often with settings from an older Minecraft. */
public final class OwnKeys {
	/** The keys that only do something while their feature is on. */
	private static final Map<Module, KeyMapping> KEYS = Map.ofEntries(Map.entry(Modules.ZOOM, PneumonoClient.ZOOM_KEY),
			Map.entry(Modules.FREELOOK, PneumonoClient.FREELOOK_KEY),
			Map.entry(Modules.FREECAM, PneumonoClient.FREECAM_KEY),
			Map.entry(Modules.AUTO_CLICKER, PneumonoClient.AUTO_CLICK_KEY),
			Map.entry(Modules.ANTI_DROP, PneumonoClient.ANTI_DROP_KEY),
			Map.entry(Modules.SCREENSHOTS, PneumonoClient.SCREENSHOTS_KEY),
			Map.entry(Modules.WAYPOINTS, PneumonoClient.WAYPOINT_KEY));

	private OwnKeys() {}

	/** The key that belongs to a feature, or null. */
	public static KeyMapping of(Module module) {
		return KEYS.get(module);
	}

	/** Whether this key belongs to a feature that is off. It stays in the settings, but does nothing and is in nobody's way. */
	private static boolean sleeps(KeyMapping key) {
		if (key.getName().equals("totemcounter.reset")) return PackMods.TOTEMS.off();
		if (key == PneumonoClient.CLEAR_WAYPOINTS_KEY) return !Modules.WAYPOINTS.on();
		for (Map.Entry<Module, KeyMapping> own : KEYS.entrySet()) if (own.getValue() == key) return !own.getKey().on();
		return false;
	}

	/** What the player put on the key that this one of the client starts out on, or null. That goes first until the player picks another key here. */
	public static KeyMapping takenBy(KeyMapping ours) {
		if (!ours.isDefault()) return null;
		for (KeyMapping other : Minecraft.getInstance().options.keyMappings) {
			if (other != ours && !other.isDefault() && ours.same(other) && !sleeps(other)) return other;
		}
		return null;
	}

	/** Like: Right Shift is already "Sneak" */
	public static String taken(KeyMapping ours, KeyMapping other) {
		return ours.getTranslatedKeyMessage().getString() + " is already \"" + I18n.get(other.getName()) + "\"";
	}
}
