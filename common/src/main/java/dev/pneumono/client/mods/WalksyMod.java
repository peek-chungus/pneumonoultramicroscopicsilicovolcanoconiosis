package dev.pneumono.client.mods;

import main.walksy.lib.core.gui.WalksyLibPanelScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** One of Walksy's mods that servers can switch off, so they have to know about it while it is on. */
public final class WalksyMod extends OwnSwitchMod {
	/** The game has pictures of items from before the last switch. {@code ItemIconsAgainMixin} asks this. */
	public static boolean oldIcons;

	private final String mod;

	WalksyMod(String id, String name, String description, Category category, String mod, String settings) {
		super(id, name, description, category, mod, settings, "modEnabled", null);
		this.mod = mod;
	}

	@Override
	public Screen screen(Screen parent) {
		return Library.settings(parent, name, mod);
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		super.switched(mc, first);
		oldIcons = !first;
		WalksyServers.switched(mc);
	}

	/** Only there with the mod. */
	private static final class Library {
		static Screen settings(Screen parent, String title, String mod) {
			return new WalksyLibPanelScreen(parent, title).preselect(mod);
		}
	}
}
