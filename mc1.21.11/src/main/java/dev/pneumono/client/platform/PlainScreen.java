package dev.pneumono.client.platform;

import net.minecraft.client.gui.GuiGraphics;

/** The game's title screen, which draws what every screen draws, without its own logo and texts. */
public interface PlainScreen {
	void pneumono$drawPlain(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks);

	/** The little pictures for an invite to a Realm, for news about them and so on, where the game's own button for Realms would be. */
	void pneumono$drawRealmsNews(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks);
}
