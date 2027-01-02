package dev.pneumono.client.platform;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;

/** The game's own title screen with its buttons and their behavior, but none of its drawing. */
public abstract class TitleBase extends TitleScreen {
	/** How far the pictures for Realms news stick out of the top of their button and to the right, so that they leave its name free. */
	private static final int OUT_TOP = 10, OUT_RIGHT = 2;

	protected abstract void drawBackground(Draw draw);

	protected abstract void drawOver(Draw draw, int mouseX, int mouseY);

	/** The button for Realms, or null if there is none. */
	protected abstract Button realms();

	@Override
	public final void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
		drawBackground(new Draw(graphics));
	}

	@Override
	public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
		((PlainScreen) this).pneumono$drawPlain(graphics, mouseX, mouseY, partialTicks);
		Draw draw = new Draw(graphics);
		Button realms = realms();
		if (realms != null) {
			// The game puts them 3 from the right end and from the top of its own button.
			draw.push(realms.getRight() + OUT_RIGHT - (width / 2 + 100 - 3), realms.getY() - OUT_TOP - (height / 4 + 96 + 3), 1);
			((PlainScreen) this).pneumono$drawRealmsNews(graphics, mouseX, mouseY, partialTicks);
			draw.pop();
		}
		drawOver(draw, mouseX, mouseY);
	}
}
