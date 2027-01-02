package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.Module;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** The switch for uku's Armor HUD, a mod that comes with our install packs. {@code UkuArmorMixin} asks this before that mod shows anything. */
public final class ArmorDisplay extends Module {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("ukus-armor-hud");
	/** While the mod's own settings are being opened. */
	private boolean opening;

	ArmorDisplay() {
		super("armor", "Armor", "Your armor next to the hotbar, and a warning before a piece breaks. Made by the mod uku's Armor HUD", Category.HUD, false);
	}

	/** Without the mod there is nothing to switch. */
	@Override
	public boolean hasTile() {
		return LOADED;
	}

	@Override
	public boolean shared() {
		return LOADED;
	}

	/** Baseline mode leaves other mods alone. The mod's own settings show what is saved there, and the armor behind them, also while this is off. */
	public boolean hides() {
		if (PneumonoClient.BASELINE || on() || opening) return false;
		Screen screen = Game.screen();
		return screen == null || !screen.getClass().getName().startsWith("ru.berdinskiybear.armorhud.");
	}

	/** The mod's own settings: where the armor is, numbers instead of bars, and more. Only with the mod. */
	public Screen screen(Screen parent) {
		opening = true;
		try {
			return UkuArmor.settings(parent);
		} finally {
			opening = false;
		}
	}

	/** Tells the layout where the armor is, so that no box is over it. The game's GUI unit is given in HUD units. */
	public void keepFree(HudLayout layout, float gameUnit) {
		if (LOADED) UkuArmor.keepFree(layout, gameUnit, on());
	}
}
