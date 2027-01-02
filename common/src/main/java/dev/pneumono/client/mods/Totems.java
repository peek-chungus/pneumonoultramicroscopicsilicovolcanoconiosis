package dev.pneumono.client.mods;

import dev.pneumono.client.platform.Game;
import net.minecraft.client.gui.screens.Screen;
import net.uku3lig.totemcounter.UkulibHook;

/** The switch for uku's Totem Counter. {@code TotemCounterMixin} and {@code TotemResetMixin} ask it. The mod's own settings stay as they are. */
public final class Totems extends OtherMod {
	/** While the mod's own settings are being opened. */
	private boolean opening;

	Totems() {
		super("totem_counter", "Totem counter", "Counts your totems above the hotbar, and writes behind the names of players how many they used up. Made by the mod Totem Counter",
				Category.HUD, "totemcounter");
	}

	/** The mod's own settings show what is saved there, also while this is off. */
	public boolean hides() {
		if (!off() || opening) return false;
		Screen screen = Game.screen();
		return screen == null || !screen.getClass().getName().startsWith("net.uku3lig.totemcounter.");
	}

	@Override
	public Screen screen(Screen parent) {
		opening = true;
		try {
			return Uku.settings(parent);
		} finally {
			opening = false;
		}
	}

	/** Only there with the mod. */
	private static final class Uku {
		static Screen settings(Screen parent) {
			return new UkulibHook().supplyConfigScreen().apply(parent);
		}
	}
}
