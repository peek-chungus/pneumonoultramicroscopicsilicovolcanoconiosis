package dev.pneumono.client.mods;

import net.minecraft.client.Minecraft;

/** One of Walksy's mods that servers can switch off, so they have to know about it while it is on. */
public final class WalksyMod extends WalksyPage {
	/** The game has pictures of items from before the last switch. {@code ItemIconsAgainMixin} asks this. */
	public static boolean oldIcons;

	WalksyMod(String id, String name, String description, Category category, String mod, String settings) {
		super(id, name, description, category, mod, settings);
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		super.switched(mc, first);
		oldIcons = !first;
		WalksyServers.switched(mc);
	}
}
