package dev.pneumono.client;

import dev.pneumono.core.Module;
import net.fabricmc.loader.api.FabricLoader;

/** The switch for the mod AppleSkin, which comes with our install packs. {@link AppleSkinSwitch} asks this before AppleSkin shows anything. */
public final class Saturation extends Module {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("appleskin");

	Saturation() {
		super("saturation", "Saturation", "Shows your saturation (hidden hunger, used up first) and what food gives, on the hunger bar and in item descriptions. Made by the mod AppleSkin",
				Category.HUD, false);
	}

	/** Without AppleSkin there is nothing to switch. */
	@Override
	public boolean hasTile() {
		return LOADED;
	}
}
