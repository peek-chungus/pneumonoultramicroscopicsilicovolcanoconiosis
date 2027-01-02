package dev.pneumono.client.platform;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The game's text box without its looks. The screen writes the text, so only it knows where each letter is. */
public abstract class TextBox extends EditBox {
	protected TextBox(Font font, int x, int y, int width, int height, Component name) {
		super(font, x, y, width, height, name);
		setBordered(false);
		setTextColor(0);
		setTextShadow(false);
	}

	/** Before which letter the cursor goes when the mouse is here. */
	protected abstract int letterAt(double x);

	/** The game shows letters that are still being put together, as in Chinese, and tells the system where that happens. */
	@Override
	public final void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
		if (getHighlighted().isEmpty()) super.extractWidgetRenderState(graphics);
		else if (isHovered()) graphics.requestCursor(CursorTypes.IBEAM);
	}

	@Override
	public final void onClick(MouseButtonEvent event, boolean doubleClick) {
		super.onClick(event, false);
		moveCursorTo(letterAt(event.x()), event.hasShiftDown());
		if (!doubleClick) return;
		moveCursorToEnd(false);
		setHighlightPos(0);
	}

	@Override
	protected final void onDrag(MouseButtonEvent event, double dx, double dy) {
		moveCursorTo(letterAt(event.x()), true);
	}
}
