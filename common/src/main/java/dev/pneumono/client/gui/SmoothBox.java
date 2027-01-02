package dev.pneumono.client.gui;

import dev.pneumono.client.platform.TextBox;
import dev.pneumono.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** A text box in the letters of the client's menus. */
final class SmoothBox extends TextBox {
	private final float dots;
	/** What was written last, and which part of it had room. */
	private String text = "";
	private String shown = "";
	private int from;

	SmoothBox(int x, int y, int width, int height, float dots, String name) {
		super(Minecraft.getInstance().font, x, y, width, height, Component.literal(name));
		this.dots = dots;
	}

	private float width(String text) {
		return Paint.width(text, Shapes.TEXT, false, dots);
	}

	@Override
	protected int letterAt(double x) {
		int at = 0;
		while (at < shown.length() && getX() + (width(shown.substring(0, at)) + width(shown.substring(0, at + 1))) / 2 < x) at++;
		return from + at;
	}

	/** The end of a long text shows while the player types there, and any other part once the cursor goes to it. */
	private void scroll(int cursor) {
		text = getValue();
		from = Math.min(from, cursor);
		while (width(text.substring(from, cursor)) > getWidth()) from++;
		while (from > 0 && width(text.substring(from - 1)) <= getWidth()) from--;
		int end = text.length();
		while (end > cursor && width(text.substring(from, end)) > getWidth()) end--;
		shown = text.substring(from, end);
	}

	void write(Paint paint, Theme theme) {
		int cursor = Math.min(getCursorPosition(), getValue().length());
		if (!text.equals(getValue()) || cursor < from || cursor > from + shown.length()) scroll(cursor);
		float middle = getY() + getHeight() / 2F, at = getX() + width(shown.substring(0, cursor - from));
		String chosen = getHighlighted();
		if (!chosen.isEmpty()) {
			// The cursor is at one end of it.
			float width = width(chosen), start = text.startsWith(chosen, cursor) && !text.startsWith(chosen, cursor - chosen.length()) ? at : at - width;
			float left = Math.max(getX() - 1, start - 1), right = Math.min(getX() + getWidth() + 1, start + width + 1);
			paint.round(left, middle - 5, right - left, 10, 2, Theme.alpha(theme.accent, 90));
		}
		paint.text(shown, getX(), middle, Shapes.TEXT, false, theme.text);
		if (isFocused() && System.nanoTime() / 500_000_000L % 2 == 0) paint.rect(at + 0.4F, middle - 4.5F, paint.hair(), 9, theme.text);
	}
}
