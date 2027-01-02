package dev.pneumono.client.mods;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.Module;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The switch for a mod that others made and that comes with our install packs. Off until the player wants it, and then as if it were not there. */
public class OtherMod extends Module {
	/** Without the mod there is nothing to switch, and baseline mode leaves other mods alone. */
	protected final boolean loaded;
	/** What the mod was told last. */
	protected Boolean told;

	OtherMod(String id, String name, String description, Category category, String mod) {
		super(id, name, description, category, false);
		loaded = FabricLoader.getInstance().isModLoaded(mod);
	}

	@Override
	public boolean hasTile() {
		return loaded;
	}

	@Override
	public boolean shared() {
		return loaded;
	}

	/** What the mixins into the mod ask. */
	public boolean off() {
		return !PneumonoClient.BASELINE && !on();
	}

	/** The mod's own settings, for the dots on the tile. Null if there are none that we can open. Only with the mod. */
	public Screen screen(Screen parent) {
		return null;
	}

	public void tick(Minecraft mc) {
		if (!loaded || PneumonoClient.BASELINE || told != null && told == on()) return;
		boolean first = told == null;
		told = on();
		switched(mc, first);
	}

	/** In the first tick of the game, and right after each switch. */
	void switched(Minecraft mc, boolean first) {}
}
