package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.Presets;
import dev.pneumono.client.Presets.Preset;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudPreset;
import dev.pneumono.core.Setup;
import dev.pneumono.core.Theme;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;

/** Setups as cards with a small picture of their HUD. A click uses one, its dots show what it changes. The last card keeps how it is now. */
final class PresetsPage {
	private static final int COLUMNS = 3, GAP = 6, PAD = 4, TEXTS = 25, DOTS = 14;
	/** Two rows of cards need this much. */
	private static final int TWO_ROWS = 170;
	/** The pictures show a smaller screen than the real one, or nobody could read what is on it. */
	private static final float CLOSER = 0.55F;

	private static final class Card {
		/** Null for the one that saves. */
		final Preset preset;
		final HudPreset hud;
		final boolean inUse;
		final HudRenderer picture = new HudRenderer();
		final Motion light = new Motion(), on = new Motion();
		KeyStop stop, dots;
		int row, x;

		Card(Preset preset) {
			this.preset = preset;
			hud = preset == null ? null : preset.setup().hud(Modules.HUD);
			inUse = preset != null && Presets.inUse(preset.setup());
		}

		String says() {
			return preset == null ? "Save how it is now" : preset.name() + ", " + preset.about() + (inUse ? ", in use" : "");
		}
	}

	private final MenuScreen menu;
	private List<Card> cards = List.of();
	private final List<KeyStop> stops = new ArrayList<>();
	private int top;
	private int width;
	private int height;
	private int visible;
	private int first;

	PresetsPage(MenuScreen menu) {
		this.menu = menu;
	}

	/** Looks up which setups there are and which of them are in use. Call {@link #layOut} and {@link #place} next. */
	void refresh() {
		List<Card> next = new ArrayList<>();
		for (Preset preset : Presets.all()) next.add(new Card(preset));
		next.add(new Card(null));
		cards = next;
		stops.clear();
		for (Card card : cards) {
			stops.add(card.stop = new KeyStop(0, 0, 0, 0, card::says, event -> selects(event, () -> use(card))));
			if (card.preset != null) stops.add(card.dots = new KeyStop(0, 0, DOTS, DOTS, () -> card.preset.name() + " details", event -> selects(event, () -> details(card))));
		}
	}

	private static boolean selects(KeyEvent event, Runnable run) {
		if (!event.isSelection()) return false;
		run.run();
		return true;
	}

	void layOut(int left, int right, int body) {
		visible = body >= TWO_ROWS ? 2 : 1;
		height = (body + GAP) / visible - GAP;
		width = (right - left + GAP) / COLUMNS - GAP;
		for (int i = 0; i < cards.size(); i++) {
			cards.get(i).row = i / COLUMNS;
			cards.get(i).x = left + (right - left + GAP) * (i % COLUMNS) / COLUMNS;
		}
	}

	int rows() {
		return Math.ceilDiv(cards.size(), COLUMNS);
	}

	int visible() {
		return visible;
	}

	/** Puts the cards on the screen, starting with this row. */
	void place(int top, int first) {
		this.top = top;
		this.first = first;
		for (Card card : cards) {
			card.stop.setX(card.x);
			card.stop.setY(y(card));
			card.stop.setWidth(width);
			card.stop.setHeight(height);
			if (card.dots == null) continue;
			card.dots.setX(card.x + width - DOTS);
			card.dots.setY(y(card) + height - TEXTS);
		}
	}

	List<KeyStop> stops() {
		return stops;
	}

	/** The first row to show so that this can be seen. */
	int firstFor(GuiEventListener focused) {
		for (Card card : cards) if (card.stop == focused || card.dots != null && card.dots == focused) return Math.clamp(first, card.row - visible + 1, card.row);
		return first;
	}

	private int y(Card card) {
		return top + (card.row - first) * (height + GAP);
	}

	private boolean shows(Card card) {
		return card.row >= first && card.row < first + visible;
	}

	/** Returns what the card under the mouse or chosen with the keyboard does, or null. */
	String draw(Paint paint, Theme theme, float sink, int mouseX, int mouseY) {
		String help = null;
		for (Card card : cards) {
			if (!shows(card)) continue;
			boolean onDots = card.dots != null && (card.dots.chosen() || overDots(card, mouseX, mouseY)), lit = onDots || card.stop.chosen() || over(card, mouseX, mouseY);
			float light = card.light.go(lit), on = card.on.at(card.inUse), x = card.x, y = y(card) + sink - 1.4F * light;
			paint.glow(x, y + 3, width, height, 7, 7, Theme.alpha(0, Math.round((theme.light() ? 50 : 110) * light)));
			if (light > 0) paint.round(x, y, width, height, 7, Theme.alpha(theme.panel, Math.round(255 * light)));
			paint.round(x, y, width, height, 7, Paint.mix(Theme.alpha(theme.text, 10 + Math.round(9 * light)), Theme.alpha(theme.accent, 46), on));
			paint.ring(x, y, width, height, 7, Paint.mix(Paint.mix(Theme.alpha(theme.text, 22), Theme.alpha(theme.text, 150), light), theme.accent, on));
			if (card.preset == null) {
				paint.icon("plus", x + width / 2F - 9, y + height * 0.36F - 9, 18, light > 0.5F ? theme.accent : theme.dim, theme.dim);
				paint.centered(paint.fit("Save how it is now", Shapes.TEXT, true, width - 8), x + width / 2F, y + height * 0.64F, Shapes.TEXT, true, theme.text);
				if (lit) help = "Keeps everything you have on, with its settings and where it is.";
				continue;
			}
			Shapes.view(paint, theme, x + PAD, y + PAD, width - 2 * PAD, height - PAD - TEXTS, 4);
			paint.text(paint.fit(card.preset.name(), Shapes.TEXT, true, width - 8 - DOTS), x + 6, y + height - 17, Shapes.TEXT, true, theme.text);
			paint.text(paint.fit(card.preset.about(), Shapes.SMALL, false, width - 12), x + 6, y + height - 7.5F, Shapes.SMALL, false, theme.dim);
			Shapes.dots(paint, x + width - 12, y + height - 17, onDots ? theme.accent : Paint.mix(theme.dim, theme.text, light));
			if (lit) help = onDots ? "Shows what it changes, and its code for a friend." : card.inUse ? "You are using this one." : "Click to use it. Undo brings back what you had.";
		}
		return help;
	}

	/** The real HUD boxes, shrunk. Each of them comes in its own letters, so this is not part of {@link #draw}. */
	void drawPictures(Draw draw, Theme theme, int screenWidth, int screenHeight) {
		// They can't fade, so they come once most of the page is there.
		if (Paint.screenFade() < 0.6F) return;
		int wide = Math.round(screenWidth * CLOSER), high = Math.round(screenHeight * CLOSER), w = width - 2 * PAD, h = height - PAD - TEXTS;
		float shrink = Math.min(w / (float) wide, h / (float) high);
		for (Card card : cards) {
			if (!shows(card) || card.preset == null) continue;
			int x = card.x + PAD, y = y(card) + PAD;
			draw.clip(x, y, x + w, y + h);
			draw.push(x, y, shrink);
			// As wide as the whole field, whatever shape that has.
			int fieldWide = Math.round(w / shrink), fieldHigh = Math.round(h / shrink);
			PresetScreen.drawHotbar(draw, fieldWide, fieldHigh);
			card.picture.draw(draw, fieldWide, fieldHigh, card.hud);
			draw.pop();
			draw.unclip();
			String tag = card.inUse ? "In use" : card.preset.setup().hudOnly() ? "HUD only" : null;
			if (tag == null) continue;
			Paint paint = Paint.on(draw);
			float size = paint.width(tag, Shapes.SMALL, true) + 8, left = x + w - size - 3, up = y + h - 13;
			paint.round(left, up, size, 10, 5, card.inUse ? theme.accent : Theme.alpha(theme.panel, 220));
			paint.centered(tag, left + size / 2, up + 5, Shapes.SMALL, true, card.inUse ? theme.onAccent : theme.text);
			paint.done();
		}
	}

	private boolean over(Card card, double x, double y) {
		return shows(card) && x >= card.x && x < card.x + width && y >= y(card) && y < y(card) + height;
	}

	private boolean overDots(Card card, double x, double y) {
		return over(card, x, y) && x >= card.x + width - DOTS && y >= y(card) + height - TEXTS && y < y(card) + height - TEXTS + DOTS;
	}

	boolean clicked(MouseButtonEvent event) {
		for (Card card : cards) {
			if (!over(card, event.x(), event.y())) continue;
			boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
			if (card.dots != null && (right || overDots(card, event.x(), event.y()))) details(card);
			else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) use(card);
			return true;
		}
		return false;
	}

	private void use(Card card) {
		if (card.preset == null) {
			Game.setScreen(new PresetScreen(menu, "", Presets.now(), false));
			return;
		}
		if (card.inUse) return;
		Presets.use(card.preset.setup());
		menu.presetUsed("Now using " + card.preset.name());
		// The cards are new ones now, and the keyboard goes on from the same place.
		for (Card now : cards) if (now.preset != null && now.preset.name().equals(card.preset.name())) menu.setFocused(now.stop);
	}

	private void details(Card card) {
		Game.setScreen(new PresetScreen(menu, card.preset.name(), card.preset.setup(), card.preset.own()));
	}

	/** Shows what is in a friend's code. Nothing changes before the player says so. Returns what is wrong, or nothing. */
	String paste(String text) {
		try {
			Setup setup = Setup.parse(text);
			Game.setScreen(new PresetScreen(menu, setup.hudOnly() ? "A friend's HUD" : "A friend's setup", setup, false));
			return "";
		} catch (IllegalArgumentException e) {
			return e.getMessage();
		}
	}
}
