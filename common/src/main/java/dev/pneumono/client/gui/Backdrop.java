package dev.pneumono.client.gui;

import dev.pneumono.client.platform.Draw;
import net.minecraft.client.Minecraft;

/** What every client menu draws behind its content. */
final class Backdrop {
	private Backdrop() {}

	/** The game or, outside a world, the land, behind glass. Returns false if the game should draw what it has behind its own menus. */
	static boolean draw(Draw draw) {
		boolean glass = GlassPane.usable();
		if (Minecraft.getInstance().level == null) Scenery.SHARED.draw(draw, !glass);
		else if (!glass) return false;
		if (glass) GlassPane.begin(draw);
		return true;
	}

	/** Only the land, blurred, and nothing in a world. */
	static void plain(Draw draw) {
		if (Minecraft.getInstance().level == null) Scenery.SHARED.draw(draw, true);
	}
}
