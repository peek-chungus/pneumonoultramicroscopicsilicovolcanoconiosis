package dev.pneumono.client.mods;

import dev.pneumono.client.platform.Game;
import net.minecraft.client.Minecraft;

/** Shows the game's own hitboxes, the ones of F3 and B, the way the mod Combat Hitboxes+ draws them. */
public final class Hitboxes extends OwnSwitchMod {
	/** Whether the player had the game's own boxes on before this went on. They stay then when it goes off. */
	private boolean before;

	Hitboxes() {
		super("hitboxes", "Hitboxes", "Shows a box around players and mobs, red when a hit would count and orange behind a shield. F3 and B hide it too. Made by the mod Combat Hitboxes+",
				Category.VISUAL, "combat-hitboxes", "me.truewulf.box.Config", "enabled", type -> type.getMethod("getInstance").invoke(null));
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		super.switched(mc, first);
		// The game remembers its hitboxes itself.
		if (first) return;
		if (on()) before = Game.hitboxes();
		Game.showHitboxes(on() || before);
	}
}
