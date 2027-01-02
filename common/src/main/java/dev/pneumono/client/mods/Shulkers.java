package dev.pneumono.client.mods;

import com.misterpemodder.shulkerboxtooltip.ShulkerBoxTooltip;
import com.misterpemodder.shulkerboxtooltip.impl.config.Configuration;
import com.misterpemodder.shulkerboxtooltip.impl.config.ConfigurationHandler;
import com.misterpemodder.shulkerboxtooltip.impl.config.gui.ConfigScreen;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The switch for Shulker Box Tooltip. That mod works with a copy of its saved settings, which it makes anew when a world opens or the
 * player saves other ones. Only that copy says that it is off, so the player's own settings stay as they are.
 */
public final class Shulkers extends OtherMod {
	Shulkers() {
		super("shulker_tooltip", "Shulker preview", "Hold Alt over a shulker box to see all that is inside. Made by the mod Shulker Box Tooltip", Category.GAMEPLAY, "shulkerboxtooltip");
	}

	@Override
	public Screen screen(Screen parent) {
		return Tooltip.settings(parent);
	}

	/** Every tick, because the mod can make a new copy at any time. */
	@Override
	public void tick(Minecraft mc) {
		if (loaded && !PneumonoClient.BASELINE) Tooltip.set(on());
	}

	/** Only there with the mod. */
	private static final class Tooltip {
		static Screen settings(Screen parent) {
			return new ConfigScreen<>(parent, ShulkerBoxTooltip.configTree, ShulkerBoxTooltip.savedConfig, ConfigurationHandler::saveToFile);
		}

		static void set(boolean on) {
			Configuration now = ShulkerBoxTooltip.config, saved = ShulkerBoxTooltip.savedConfig;
			now.preview.enable = on && saved.preview.enable;
			now.tooltip.type = on ? saved.tooltip.type : Configuration.ShulkerBoxTooltipType.VANILLA;
			now.tooltip.hideShulkerBoxLore = on && saved.tooltip.hideShulkerBoxLore;
			// See ShulkerServersMixin.
			now.preview.serverIntegration = false;
		}
	}
}
