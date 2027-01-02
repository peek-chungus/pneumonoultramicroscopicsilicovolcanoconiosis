package dev.pneumono.client.platform;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The game's title screen, which draws what every screen draws, without its own logo and texts. */
public interface PlainScreen {
	void pneumono$drawPlain(GuiGraphicsExtractor graphics);

	/** The little pictures for an invite to a Realm, for news about them and so on, where the game's own button for Realms would be. */
	void pneumono$drawRealmsNews(GuiGraphicsExtractor graphics);
}
