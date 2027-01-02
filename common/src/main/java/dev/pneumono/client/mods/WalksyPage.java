package dev.pneumono.client.mods;

import main.walksy.lib.core.gui.WalksyLibPanelScreen;
import net.minecraft.client.gui.screens.Screen;

/** One of Walksy's mods. They all have their settings on a page of the same library. */
class WalksyPage extends OwnSwitchMod {
	private final String mod;

	WalksyPage(String id, String name, String description, Category category, String mod, String settings) {
		super(id, name, description, category, mod, settings, "modEnabled", null);
		this.mod = mod;
	}

	@Override
	public Screen screen(Screen parent) {
		return Library.settings(parent, name, mod);
	}

	/** Only there with the mod. */
	private static final class Library {
		static Screen settings(Screen parent, String title, String mod) {
			return new WalksyLibPanelScreen(parent, title).preselect(mod);
		}
	}
}
