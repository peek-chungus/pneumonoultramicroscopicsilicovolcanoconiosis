package dev.pneumono.client.gui;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Quads;
import dev.pneumono.client.shots.Shot;
import dev.pneumono.client.shots.ShotPictures;
import dev.pneumono.client.shots.Shots;
import dev.pneumono.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;

/** What the popup and the menus for screenshots have in common: the pictures, and the small buttons on them. */
final class ShotArt {
	/** What a small button on a picture does. */
	enum Tool {
		COPY("copy", "Copy"), FAVORITE("favorites", "Favorite"), DELETE("trash", "Delete");

		final String icon;
		final String label;

		Tool(String icon, String label) {
			this.icon = icon;
			this.label = label;
		}

		String label(Shot shot, boolean sure) {
			return this == DELETE && sure ? "Click again to delete" : this == FAVORITE && Shots.favorite(shot) ? "No favorite any more" : label;
		}
	}

	static final Tool[] TOOLS = Tool.values();
	private static final int RED = 0xFFE5484D;
	/** Sizes in steps, so that a window that slowly changes its size does not read everything again each time. */
	private static final int STEP = 64;

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT);

	private ShotArt() {}

	static String date(Shot shot) {
		// Java puts a narrow space before AM and PM, which our letters do not have.
		return DATE.format(Instant.ofEpochMilli(shot.time()).atZone(ZoneId.systemDefault())).replace('\u202F', ' ');
	}

	/** One that is about as large as this place. */
	static ShotPictures.Picture picture(Shot shot, float width, float height, float dots) {
		return ShotPictures.get(shot, steps(width * dots), steps(height * dots));
	}

	private static int steps(float dots) {
		return Math.max(1, (int) Math.ceil(dots / STEP)) * STEP;
	}

	/** Fills the whole place, and cuts off what is too much at two sides. The corners are round. */
	static void draw(Draw draw, ShotPictures.Picture picture, float x, float y, float width, float height, float corner, float visible) {
		float dots = draw.dots();
		int left = Math.round(x * dots), top = Math.round(y * dots), w = Math.round((x + width) * dots) - left, h = Math.round((y + height) * dots) - top;
		if (!picture.ready() || w < 1 || h < 1) return;
		float shape = picture.width() / (float) picture.height(), across = Math.min(1, w / (float) h / shape), down = Math.min(1, shape / (w / (float) h));
		int r = Math.min(Math.round(corner * dots), Math.min(w, h) / 2), color = Theme.alpha(0xFFFFFF, Math.round(255 * Math.clamp(visible, 0, 1)));
		Quads kept = picture.kept(left, top, w, h, r, color);
		if (kept != null) {
			draw.quads(kept, 1 / dots);
			return;
		}
		float[] places = new float[(2 * r + 1) * 8];
		int at = 0;
		for (int i = 0; i <= 2 * r; i++) {
			// The rows at the top and at the bottom get shorter one by one.
			int row = i < r ? i : i == r ? r : h - 1 - (2 * r - i), rows = i == r ? h - 2 * r : 1;
			double off = i == r ? 0 : r - (i < r ? i : 2 * r - i) - 0.5;
			int inset = i == r ? 0 : (int) Math.round(r - Math.sqrt((double) r * r - off * off));
			places[at++] = left + inset;
			places[at++] = top + row;
			places[at++] = left + w - inset;
			places[at++] = top + row + rows;
			places[at++] = (1 - across) / 2 + across * inset / w;
			places[at++] = (1 - down) / 2 + down * row / h;
			places[at++] = (1 + across) / 2 - across * inset / w;
			places[at++] = (1 - down) / 2 + down * (row + rows) / h;
		}
		draw.quads(picture.keep(places), 1 / dots);
	}

	/** A square button that lights up, on top of a picture. */
	static void tool(Paint paint, Theme theme, Tool tool, Shot shot, float x, float y, float side, float light, boolean sure) {
		boolean on = tool == Tool.FAVORITE && Shots.favorite(shot), red = tool == Tool.DELETE;
		int lit = red ? RED : theme.accent, ink = Paint.mix(on ? theme.accent : theme.text, red ? 0xFFFFFFFF : theme.onAccent, light);
		if (sure) {
			light = 1;
			ink = 0xFFFFFFFF;
		}
		paint.round(x, y, side, side, side * 0.28F, Paint.mix(Theme.alpha(theme.panel, 225), lit, light));
		paint.ring(x, y, side, side, side * 0.28F, Paint.mix(Theme.alpha(theme.text, 40), Theme.alpha(0xFFFFFF, 90), light));
		float icon = side * 0.62F;
		paint.icon(on ? "star" : tool.icon, x + (side - icon) / 2, y + (side - icon) / 2, icon, ink, ink);
	}

	static void click() {
		AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
	}

	/** Where a picture is in a list, or -1. */
	static int find(List<Shot> shots, Shot shot) {
		return shot == null ? -1 : shots.indexOf(shot);
	}
}
