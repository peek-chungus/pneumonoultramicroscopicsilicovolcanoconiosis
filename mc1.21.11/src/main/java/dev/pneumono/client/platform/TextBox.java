package dev.pneumono.client.platform;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** The game's text box without its looks. The screen writes the text, so only it knows where each letter is. */
public abstract class TextBox extends EditBox {
	/** The text that was told last. */
	private String told = "";

	protected TextBox(Font font, int x, int y, int width, int height, Component name) {
		super(font, x, y, width, height, name);
		setBordered(false);
		setTextColor(0);
		setTextShadow(false);
	}

	/** This version also tells the old text again when only the cursor moves. A list that is searched went back to its top each time. */
	@Override
	public final void setResponder(Consumer<String> responder) {
		told = getValue();
		super.setResponder(text -> {
			if (text.equals(told)) return;
			told = text;
			responder.accept(text);
		});
	}

	/** Before which letter the cursor goes when the mouse is here. */
	protected abstract int letterAt(double x);

	@Override
	public final void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
		if (isHovered()) graphics.requestCursor(CursorTypes.IBEAM);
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
