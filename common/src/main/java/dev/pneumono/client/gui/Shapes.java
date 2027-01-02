package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;
import dev.pneumono.core.Theme;

/** What the client's screens are made of: panels, switches, sliders and so on. Their colors are flat, without gradients. All of it is as big as it looks good at 360 units of height. */
final class Shapes {
	/** Sizes of texts. */
	static final float TEXT = 7.4F, SMALL = 6.6F, HEADING = 8.4F;
	/** The corner of a panel, before the player changes how round everything is. */
	static final float PANEL = 11;
	static final int SWITCH_WIDTH = 20, SWITCH_HEIGHT = 11;

	private Shapes() {}

	static void panel(Paint paint, Theme theme, float x, float y, float width, float height) {
		float corner = corner(PANEL);
		if (paint.glass(x, y, width, height, corner)) return;
		float dark = (float) Modules.GLASS.look().darkness();
		paint.glow(x, y + 5, width, height, corner, 22, Theme.alpha(0, theme.light() ? 70 : 120));
		// Nothing is blurred behind it, so less may show through.
		paint.round(x, y, width, height, corner, Theme.alpha(theme.panel, Math.round(255 * (0.8F + 0.2F * dark))));
		paint.ring(x, y, width, height, corner, Theme.alpha(theme.text, 28));
	}

	/** How round something is that has this corner at first. */
	static float corner(float usual) {
		return usual * (float) (Modules.GLASS.radius.get() / 100);
	}

	/** A quiet field, like the one for the search. */
	static void field(Paint paint, Theme theme, float x, float y, float width, float height, float light) {
		paint.round(x, y, width, height, corner(5), Theme.alpha(theme.text, 12 + Math.round(8 * light)));
		paint.ring(x, y, width, height, corner(5), Paint.mix(Theme.alpha(theme.text, 22), Theme.alpha(theme.accent, 210), light));
	}

	/** Under something in a list that the mouse is on. */
	static void lit(Paint paint, Theme theme, float x, float y, float width, float height, float light) {
		if (light > 0) paint.round(x, y, width, height, 4, Theme.alpha(theme.text, Math.round(17 * light)));
	}

	/** @param on from 0 for off to 1 for on, so that it can slide over */
	static void toggle(Paint paint, Theme theme, float x, float y, float on) {
		paint.round(x, y, SWITCH_WIDTH, SWITCH_HEIGHT, SWITCH_HEIGHT / 2F, Paint.mix(Theme.alpha(theme.text, 38), theme.accent, on));
		float side = 7;
		paint.round(x + 2 + (SWITCH_WIDTH - 4 - side) * on, y + (SWITCH_HEIGHT - side) / 2, side, side, side / 2, Paint.mix(theme.dim, theme.light() ? theme.onAccent : 0xFFFFFFFF, on));
	}

	/** @param at from 0 to 1 */
	static void slider(Paint paint, Theme theme, float left, float right, float middle, float at, float light, boolean usable) {
		float x = left + (right - left) * at, side = 6.5F + light;
		paint.round(left, middle - 1, right - left, 2, 1, Theme.alpha(theme.text, 40));
		if (x > left) paint.round(left, middle - 1, x - left, 2, 1, usable ? theme.accent : theme.dim);
		if (light > 0) paint.round(x - side / 2 - 2, middle - side / 2 - 2, side + 4, side + 4, side / 2 + 2, Theme.alpha(theme.accent, Math.round(60 * light)));
		paint.round(x - side / 2, middle - side / 2, side, side, side / 2, !usable ? theme.dim : theme.light() ? theme.accent : 0xFFFFFFFF);
	}

	/** A value between two arrows. */
	static void choice(Paint paint, Theme theme, String value, float left, float right, float middle, float light, double mouseX) {
		paint.round(left - 4, middle - 6.5F, right - left + 4, 13, 4, Theme.alpha(theme.text, 14 + Math.round(8 * light)));
		boolean next = mouseX >= (left + right) / 2;
		int quiet = theme.dim, lit = Paint.mix(theme.dim, theme.text, light);
		paint.icon("back", left - 1, middle - 4, 8, next ? quiet : lit, 0);
		paint.icon("next", right - 11, middle - 4, 8, next ? lit : quiet, 0);
		paint.centered(paint.fit(value, TEXT, false, right - left - 20), (left - 4 + right) / 2, middle, TEXT, false, theme.accent);
	}

	/** Three little dots that lead to the settings. */
	static void dots(Paint paint, float left, float middle, int color) {
		for (int i = 0; i < 3; i++) paint.round(left + 2.6F * i, middle - 0.7F, 1.4F, 1.4F, 0.7F, color);
	}

	static void scrollBar(Paint paint, Theme theme, float x, float top, float height, float from, float to) {
		paint.round(x, top, 2, height, 1, Theme.alpha(theme.text, 16));
		paint.round(x, top + height * from, 2, Math.max(4, height * (to - from)), 1, Theme.alpha(theme.text, 90));
	}

	/** How many squares high the land of {@link #view} is, from left to right. */
	private static final int[] FAR = {3, 3, 4, 4, 3, 3, 2, 2, 3, 3, 4, 5, 6, 7, 9, 9, 8, 9, 9, 7, 6, 5, 4, 3}, NEAR = {3, 3, 3, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3};

	/** A small land of blocks with a volcano, behind what a setup puts on the screen. */
	static void view(Paint paint, Theme theme, float x, float y, float width, float height, float corner) {
		float square = Math.min(width / FAR.length, height / 18), step = width / FAR.length, bottom = y + height, ground = Math.max(square, 2 * corner);
		paint.round(x, y, width, height, corner, theme.sky(0.72));
		// Each of them starts at the row of the one before, so that no gap shows between them.
		for (int i = 0; i < FAR.length; i++) paint.rect(x + step * i, bottom - ground - square * FAR[i], step + (i < FAR.length - 1 ? paint.hair() : 0), square * FAR[i] + 0.5F, theme.ridge);
		paint.rect(x + step * 16, bottom - ground - square * 8, step, square * 1.6F, theme.accent);
		for (int i = 0; i < NEAR.length; i++) paint.rect(x + step * i, bottom - ground - square * (NEAR[i] - 1), step + (i < NEAR.length - 1 ? paint.hair() : 0), square * (NEAR[i] - 1) + 0.5F, theme.rockShade);
		paint.round(x, bottom - ground - 2 * corner, width, ground + 2 * corner, corner, theme.rockShade);
	}

	/** A message that stays readable over whatever is under it. */
	static void banner(Paint paint, Theme theme, String text, float x, float middle) {
		float width = paint.width(text, TEXT, false) + 16;
		paint.glow(x - width / 2, middle - 7, width, 16, 6, 8, Theme.alpha(0, 90));
		paint.round(x - width / 2, middle - 8, width, 16, 6, theme.accent);
		paint.centered(text, x, middle, TEXT, false, theme.onAccent);
	}

	static float bannerWidth(String text, float dots) {
		return Paint.width(text, TEXT, false, dots) + 16;
	}

	/** A line of normal text whose place is given by its top, like in the game. */
	static void line(Paint paint, String text, float x, float y, int color) {
		paint.text(text, x, y + 4, TEXT, false, color);
	}
}
