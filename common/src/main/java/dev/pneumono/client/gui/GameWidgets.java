package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Theme;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws the buttons, sliders and text boxes of the game's own menus in the client's style. It takes the place of the pictures
 * that the game draws them with, so they work with every menu, also those of other mods. A resource pack with own pictures wins.
 */
public final class GameWidgets {
	private enum Kind { BUTTON, SLIDER, HANDLE, TEXT, BAR, BAR_BACK, CHECK, TAB }

	private record Shape(Kind kind, boolean lit, boolean off, boolean chosen) {}

	private static final Map<Identifier, Shape> SHAPES = new HashMap<>();
	/** Which of them a resource pack changes. Asked again after each reload. */
	private static final Map<Identifier, Boolean> CHANGED = new HashMap<>();
	private static final int MOST = 400;
	/** For the light theme. */
	private static final int DARK = 0xFF2A2F33, DARK_LIT = 0xFF454D53;
	/** Where the last slider was drawn. Its handle comes right after it. */
	private static int sliderX, sliderY = Integer.MIN_VALUE, sliderWidth;
	/** The light under the mouse, for each place that something was drawn at. */
	private static final Long2ObjectOpenHashMap<Motion> LIGHTS = new Long2ObjectOpenHashMap<>();

	static {
		add("button", Kind.BUTTON);
		add("slider", Kind.SLIDER);
		add("slider_handle", Kind.HANDLE);
		add("text_field", Kind.TEXT);
		add("checkbox", Kind.CHECK);
		SHAPES.put(id("button_disabled"), new Shape(Kind.BUTTON, false, true, false));
		SHAPES.put(id("scroller"), new Shape(Kind.BAR, false, false, false));
		SHAPES.put(id("scroller_background"), new Shape(Kind.BAR_BACK, false, false, false));
		add("tab", Kind.TAB);
		SHAPES.put(id("tab_selected"), new Shape(Kind.TAB, false, false, true));
		SHAPES.put(id("tab_selected_highlighted"), new Shape(Kind.TAB, true, false, true));
		SHAPES.put(id("checkbox_selected"), new Shape(Kind.CHECK, false, false, true));
		SHAPES.put(id("checkbox_selected_highlighted"), new Shape(Kind.CHECK, true, false, true));
	}

	private GameWidgets() {}

	private static Identifier id(String name) {
		return Identifier.withDefaultNamespace("widget/" + name);
	}

	private static void add(String name, Kind kind) {
		SHAPES.put(id(name), new Shape(kind, false, false, false));
		SHAPES.put(id(name + "_highlighted"), new Shape(kind, true, false, false));
	}

	/** The resource packs may be others now. */
	public static void packsChanged() {
		CHANGED.clear();
	}

	/** False if the game should draw its own picture. The hearts and the hotbar are asked about too, in every frame, so nothing is made for them. */
	public static boolean wants(Identifier picture) {
		return Game.screen() != null && Modules.LOOK.buttons() && SHAPES.containsKey(picture) && !CHANGED.computeIfAbsent(picture, GameWidgets::changed);
	}

	/** Only for those that {@link #wants}. */
	public static void draw(Draw draw, Identifier picture, int x, int y, int width, int height, int color) {
		Shape shape = SHAPES.get(picture);
		Theme theme = Theme.current();
		// The game writes in white on all of them.
		int panel = theme.light() ? DARK : theme.panel, hover = theme.light() ? DARK_LIT : theme.hover, text = theme.light() ? 0xFFFFFFFF : theme.text;
		Paint paint = Paint.on(draw).fade((color >>> 24) / 255F);
		float corner = Math.min(5, Math.min(width, height) * 0.28F);
		switch (shape.kind) {
			case BUTTON -> {
				float light = light(x, y, width, height, shape.lit);
				paint.round(x, y, width, height, corner, Paint.mix(Theme.alpha(panel, shape.off ? 120 : 205), Theme.alpha(hover, 245), light));
				paint.ring(x, y, width, height, corner, Paint.mix(Theme.alpha(text, shape.off ? 14 : 34), Theme.alpha(theme.accent, 220), light));
			}
			case SLIDER -> {
				sliderX = x;
				sliderY = y;
				sliderWidth = width;
				paint.round(x, y, width, height, corner, Theme.alpha(panel, 205));
				paint.ring(x, y, width, height, corner, Paint.mix(Theme.alpha(text, 34), Theme.alpha(theme.accent, 220), light(x, y, width, height, shape.lit)));
			}
			case HANDLE -> {
				float light = light(-1, y, width, height, shape.lit), middle = x + width / 2F, thick = 3 + light;
				if (sliderY == y && x >= sliderX) {
					// The part before the handle has the corners of the whole slider.
					paint.done();
					draw.clip(sliderX, y, Math.round(middle), y + height);
					Paint.on(draw).fade((color >>> 24) / 255F).round(sliderX, y, sliderWidth, height, Math.min(5, height * 0.28F), Theme.alpha(theme.accent, 62 + Math.round(26 * light)));
					paint.done();
					draw.unclip();
				}
				paint.round(middle - thick / 2, y + 3, thick, height - 6, 1.5F, Paint.mix(theme.accent, 0xFFFFFFFF, 0.25F + 0.75F * light));
			}
			case TEXT -> {
				float light = light(x, y, width, height, shape.lit);
				paint.round(x, y, width, height, corner, Theme.alpha(panel, 225));
				paint.ring(x, y, width, height, corner, Paint.mix(Theme.alpha(text, 34), Theme.alpha(theme.accent, 200), light));
			}
			case TAB -> {
				float light = light(x, y, width, height, shape.lit);
				paint.round(x + 1, y, width - 2, height - 1, corner, Paint.mix(Theme.alpha(panel, shape.chosen ? 225 : 130), Theme.alpha(hover, 235), light));
				// The game itself draws a line under the open one.
				if (!shape.chosen) paint.ring(x + 1, y, width - 2, height - 1, corner, Theme.alpha(text, 20 + Math.round(40 * light)));
			}
			case BAR_BACK -> paint.round(x + 2, y, width - 3, height, 1.5F, Theme.alpha(text, 18));
			case BAR -> paint.round(x + 2, y, width - 3, height, 1.5F, Theme.alpha(text, 110));
			case CHECK -> {
				float light = light(x, y, width, height, shape.lit);
				paint.round(x, y, width, height, corner, shape.chosen ? theme.accent : Theme.alpha(panel, 205));
				paint.ring(x, y, width, height, corner, Paint.mix(Theme.alpha(text, 50), Theme.alpha(theme.accent, 220), light));
				if (shape.chosen) paint.icon("check", x + width * 0.14F, y + height * 0.14F, width * 0.72F, theme.onAccent, 0);
			}
		}
		paint.done();
	}

	private static float light(int x, int y, int width, int height, boolean lit) {
		long key = (x & 0xFFFFL) << 48 | (y & 0xFFFFL) << 32 | (width & 0xFFFFL) << 16 | height & 0xFFFFL;
		if (LIGHTS.size() > MOST) LIGHTS.clear();
		return LIGHTS.computeIfAbsent(key, k -> new Motion()).go(lit);
	}

	private static boolean changed(Identifier picture) {
		return Minecraft.getInstance().getResourceManager().getResource(picture.withPath(path -> "textures/gui/sprites/" + path + ".png")).map(file -> !file.sourcePackId().equals("vanilla")).orElse(true);
	}
}
