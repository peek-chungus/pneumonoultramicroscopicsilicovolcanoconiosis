package dev.pneumono.client.gui;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.Theme;
import net.minecraft.client.Minecraft;

/** What every client menu draws behind its content. */
final class Backdrop {
	private Backdrop() {}

	/** Outside a world this draws the volcano and returns true. In a world the caller decides what goes over the game. */
	static boolean draw(Draw draw) {
		if (Minecraft.getInstance().level != null) return false;
		Scenery.SHARED.draw(draw, true);
		return true;
	}
}
