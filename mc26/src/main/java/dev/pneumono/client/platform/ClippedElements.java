package dev.pneumono.client.platform;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

import java.util.function.Function;

/** What the game draws its screens with, which takes elements of other kinds as well. */
public interface ClippedElements {
	/** The function gets the part of the screen that may be drawn on now, or null for all of it. */
	void pneumono$add(Function<ScreenRectangle, GuiElementRenderState> element);
}
