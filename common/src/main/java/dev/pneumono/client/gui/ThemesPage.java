package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Looks;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.GlassLook;
import dev.pneumono.core.GlassPicture;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Setup;
import dev.pneumono.core.Snapshot;
import dev.pneumono.core.Theme;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** How the menus look: cards with a picture of each kind of glass, of the colors and of what the player saved, with sliders below. Everything changes at once, also this page. */
final class ThemesPage {
	private enum Part {
		GLASS("Glass", "glass"), COLORS("Colors", "themes"), SAVED("Saved", "saved");

		final String label;
		final String icon;

		Part(String label, String icon) {
			this.label = label;
			this.icon = icon;
		}
	}

	private static final int COLUMNS = 3, GAP = 5, BAR = 16, CAPTION = 14, SLIDER = 14, TOOL = 12;
	/** Two rows of cards need this much. */
	private static final int TWO_ROWS = 96;
	/** From the left end of a slider: where its number ends and where its line begins. And how much its arrow takes at the right. */
	private static final int NUMBER = 72, LINE = 80, ARROW = 15;
	private static final int UNDOS = 20;

	/** Something in the bar at the top, with the width it got. */
	private final class Chip {
		final String label;
		final String icon;
		final Runnable run;
		final Motion light = new Motion();
		final KeyStop stop;
		float x, width;

		Chip(String label, String icon, Runnable run) {
			this.label = label;
			this.icon = icon;
			this.run = run;
			stop = new KeyStop(0, 0, 0, BAR, () -> label, event -> selects(event, run));
		}

		float needs() {
			return 7 + 9 + 4 + Paint.width(label, Shapes.TEXT, false, menu.dots()) + 8;
		}

		boolean over(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= top && mouseY < top + BAR;
		}
	}

	private final class Card {
		final String name;
		final String about;
		final BooleanSupplier inUse;
		final Runnable use;
		final Supplier<GlassLook> look;
		final Supplier<GlassPicture.Colors> colors;
		final Supplier<Theme> land;
		final boolean own;
		final Motion light = new Motion(), on = new Motion();
		final KeyStop stop;
		KeyStop pencil, trash;
		int row, x;
		float shownY;

		Card(String name, String about, boolean own, BooleanSupplier inUse, Runnable use, Supplier<GlassLook> look, Supplier<GlassPicture.Colors> colors, Supplier<Theme> land) {
			this.name = name;
			this.about = about;
			this.own = own;
			this.inUse = inUse;
			this.use = use;
			this.look = look;
			this.colors = colors;
			this.land = land;
			stop = new KeyStop(0, 0, 0, 0, () -> name + ", " + about + (inUse.getAsBoolean() ? ", in use" : ""), event -> selects(event, use));
			if (!own) return;
			pencil = new KeyStop(0, 0, TOOL, TOOL, () -> "Rename " + name, event -> selects(event, () -> rename(name)));
			trash = new KeyStop(0, 0, TOOL, TOOL, () -> "Delete " + name, event -> selects(event, () -> delete(name)));
		}
	}

	/** Stays the same the next time the menu opens. */
	private static Part part = Part.GLASS;
	/** What a click on a card or Reset changed, the newest first. */
	private static final Deque<Snapshot> UNDO = new ArrayDeque<>();
	private static final LookPictures PICTURES = new LookPictures();

	private final MenuScreen menu;
	private final List<Chip> parts = new ArrayList<>();
	private final Chip reset = new Chip("Reset", "reset", this::reset);
	private final Chip save = new Chip("Save look", "plus", this::save);
	private final Motion pill = new Motion();
	private List<Card> cards = List.of();
	private List<Setting.Num> sliders = List.of();
	private final List<Motion> lights = new ArrayList<>();
	private final List<KeyStop> sliderStops = new ArrayList<>();
	private final List<AbstractWidget> stops = new ArrayList<>();
	private int left;
	private int right;
	private int top;
	private int width;
	private int height;
	private int visible;
	private int first;
	private Setting.Num dragging;
	/** The saved look that gets another name right now, or null, and where the player types it. */
	private String naming;
	private SmoothBox box;
	/** The one that goes with another click on its trash can. */
	private String deleting;

	ThemesPage(MenuScreen menu) {
		this.menu = menu;
		for (Part p : Part.values()) parts.add(new Chip(p.label, p.icon, () -> open(p)));
	}

	private static boolean selects(KeyEvent event, Runnable run) {
		if (!event.isSelection()) return false;
		run.run();
		return true;
	}

	/** Makes the cards again. Call {@link #layOut} and {@link #place} next. */
	void refresh() {
		List<Card> next = new ArrayList<>();
		switch (part) {
			case GLASS -> {
				for (GlassLook.Ready ready : GlassLook.Ready.values()) {
					next.add(new Card(ready.label, ready.about, false, () -> Modules.GLASS.look().equals(ready.look), () -> change(() -> Modules.GLASS.use(ready.look)),
							() -> ready.look, () -> GlassPicture.Colors.of(Theme.current()), () -> Theme.current().land()));
				}
				sliders = List.of(Modules.GLASS.darkness, Modules.GLASS.shine, Modules.GLASS.shadow, Modules.GLASS.bend, Modules.GLASS.radius, Modules.GLASS.dim);
			}
			case COLORS -> {
				for (Theme theme : Theme.values()) {
					boolean custom = theme == Theme.CUSTOM;
					next.add(new Card(theme.label(), about(theme), false, () -> Modules.LOOK.theme.get() == theme, () -> change(() -> Modules.LOOK.theme.set(theme)), Modules.GLASS::look,
							() -> custom ? GlassPicture.Colors.of(Modules.LOOK.own()) : GlassPicture.Colors.of(theme), () -> custom ? Modules.LOOK.own().land() : theme));
				}
				sliders = List.of(Modules.LOOK.hue, Modules.LOOK.strength, Modules.LOOK.brightness, Modules.LOOK.tint);
			}
			case SAVED -> {
				Looks.all().forEach((name, look) -> next.add(saved(name, look)));
				sliders = List.of();
			}
		}
		cards = next;
		if (naming != null && cards.stream().noneMatch(card -> card.name.equals(naming))) naming = null;
		sliderStops.clear();
		lights.clear();
		for (Setting.Num slider : sliders) {
			lights.add(new Motion());
			sliderStops.add(KeyStop.of(0, 0, 0, SLIDER, () -> slider, event -> {
				if (!KeyStop.change(slider, event)) return false;
				moved(slider);
				return true;
			}));
		}
		stops.clear();
		for (Chip chip : parts) stops.add(chip.stop);
		if (part != Part.SAVED) stops.add(reset.stop);
		stops.add(save.stop);
		for (Card card : cards) {
			stops.add(card.stop);
			if (card.own) {
				stops.add(card.pencil);
				stops.add(card.trash);
			}
		}
		stops.addAll(sliderStops);
		box = null;
		if (naming == null) return;
		box = new SmoothBox(0, 0, 10, 10, menu.dots(), "Name of this look");
		box.setMaxLength(24);
		box.setValue(naming);
		stops.add(box);
	}

	private static String about(Theme theme) {
		return switch (theme) {
			case OBSIDIAN -> "warm orange";
			case BASALT -> "cold blue";
			case SULFUR -> "yellow";
			case RHYOLITE -> "pink";
			case PUMICE -> "light";
			case CUSTOM -> "your color";
		};
	}

	private Card saved(String name, Setup look) {
		GlassLook glass = Looks.glass(look);
		Theme theme = Looks.theme(look);
		Theme.Own own = Looks.own(look);
		GlassPicture.Colors colors = theme == Theme.CUSTOM ? GlassPicture.Colors.of(own) : GlassPicture.Colors.of(theme);
		Theme land = theme == Theme.CUSTOM ? own.land() : theme;
		return new Card(name, "", true, () -> Looks.inUse(look), () -> change(() -> Looks.use(look)), () -> glass, () -> colors, () -> land);
	}

	void layOut(int left, int right, int body) {
		this.left = left;
		this.right = right;
		// As high on every part, so that the cards stay where they are.
		int room = body - BAR - GAP - 3 * SLIDER - GAP;
		visible = room >= TWO_ROWS ? 2 : 1;
		height = (room + GAP) / visible - GAP;
		width = (right - left + GAP) / COLUMNS - GAP;
		for (int i = 0; i < cards.size(); i++) {
			cards.get(i).row = i / COLUMNS;
			cards.get(i).x = left + (right - left + GAP) * (i % COLUMNS) / COLUMNS;
		}
		float x = left, needed = reset.needs() + save.needs() + GAP * 2;
		for (Chip chip : parts) needed += chip.needs();
		// Only pictures where the words have no room.
		boolean small = needed > right - left;
		for (Chip chip : parts) {
			chip.x = x;
			x += chip.width = small ? 20 : chip.needs();
		}
		save.width = small ? 20 : save.needs();
		save.x = right - save.width;
		reset.width = small ? 20 : reset.needs();
		reset.x = save.x - GAP - reset.width;
	}

	int rows() {
		return Math.max(1, Math.ceilDiv(cards.size(), COLUMNS));
	}

	int visible() {
		return visible;
	}

	/** Puts everything on the screen, starting with this row of cards. */
	void place(int top, int first) {
		this.top = top;
		this.first = first;
		for (Chip chip : parts) put(chip.stop, chip.x, top, chip.width, BAR);
		put(reset.stop, reset.x, top, reset.width, BAR);
		put(save.stop, save.x, top, save.width, BAR);
		for (Card card : cards) {
			put(card.stop, card.x, y(card), width, height);
			if (!card.own) continue;
			put(card.pencil, card.x + width - 2 * TOOL - 1, y(card) + height - CAPTION + 1, TOOL, TOOL);
			put(card.trash, card.x + width - TOOL - 1, y(card) + height - CAPTION + 1, TOOL, TOOL);
			if (box == null || !card.name.equals(naming)) continue;
			put(box, card.x + 6, y(card) + height - CAPTION + 2, width - 12 - 2 * TOOL, 10);
			box.setVisible(shows(card));
		}
		for (int i = 0; i < sliders.size(); i++) put(sliderStops.get(i), sliderX(i), sliderY(i), sliderWidth(), SLIDER);
	}

	private static void put(AbstractWidget widget, float x, float y, float width, float height) {
		widget.setX(Math.round(x));
		widget.setY(Math.round(y));
		widget.setWidth(Math.round(width));
		widget.setHeight(Math.round(height));
	}

	List<AbstractWidget> stops() {
		return stops;
	}

	/** The first row to show so that this can be seen. */
	int firstFor(GuiEventListener focused) {
		for (Card card : cards) if (card.stop == focused || card.own && (card.pencil == focused || card.trash == focused)) return Math.clamp(first, card.row - visible + 1, card.row);
		return first;
	}

	private int cardsTop() {
		return top + BAR + GAP;
	}

	private int y(Card card) {
		return cardsTop() + (card.row - first) * (height + GAP);
	}

	private boolean shows(Card card) {
		return card.row >= first && card.row < first + visible;
	}

	private int sliderWidth() {
		return (right - left - 14) / 2;
	}

	private int sliderX(int i) {
		return i % 2 == 0 ? left : right - sliderWidth();
	}

	private int sliderY(int i) {
		return cardsTop() + visible * (height + GAP) + i / 2 * SLIDER;
	}

	/** Returns what the thing under the mouse or chosen with the keyboard does, or null. */
	String draw(Paint paint, Theme theme, float sink, int mouseX, int mouseY) {
		String help = null;
		float corner = Shapes.corner(5);
		Chip open = parts.get(part.ordinal());
		paint.round(left, top, parts.getLast().x + parts.getLast().width - left, BAR, corner, Theme.alpha(theme.text, 14));
		paint.round(pill.follow(open.x), top, open.width, BAR, corner, Theme.alpha(theme.text, 34));
		for (Chip chip : parts) {
			float light = chip.light.go(chip.over(mouseX, mouseY) || chip.stop.chosen());
			chip(paint, theme, chip, Paint.mix(theme.dim, theme.text, chip == open ? 1 : light));
		}
		if (part != Part.SAVED) {
			float light = reset.light.go(reset.over(mouseX, mouseY) || reset.stop.chosen());
			paint.round(reset.x, top, reset.width, BAR, corner, Theme.alpha(theme.text, 14 + Math.round(14 * light)));
			paint.ring(reset.x, top, reset.width, BAR, corner, Theme.alpha(theme.text, 30));
			chip(paint, theme, reset, Paint.mix(theme.dim, theme.text, light));
			if (light > 0.5F) help = part == Part.GLASS ? "Back to the Default glass." : "Back to the colors it came with.";
		}
		float light = save.light.go(save.over(mouseX, mouseY) || save.stop.chosen());
		paint.round(save.x, top, save.width, BAR, corner, Paint.mix(theme.text, theme.accent, light));
		chip(paint, theme, save, Paint.mix(theme.light() ? theme.panel : 0xFF151515, theme.onAccent, light));
		if (light > 0.5F) help = "Keeps this glass and these colors, so that you can come back to them.";

		for (Card card : cards) {
			if (!shows(card)) continue;
			String said = drawCard(paint, theme, card, sink, mouseX, mouseY);
			if (said != null) help = said;
		}
		if (cards.isEmpty()) paint.centered("Make a look you like, then press Save look", (left + right) / 2F, cardsTop() + height / 2F, Shapes.TEXT, false, theme.dim);
		for (int i = 0; i < sliders.size(); i++) {
			String said = drawSlider(paint, theme, i, mouseX, mouseY);
			if (said != null) help = said;
		}
		return help;
	}

	private void chip(Paint paint, Theme theme, Chip chip, int color) {
		float middle = top + BAR / 2F;
		if (chip.stop.chosen()) paint.ring(chip.x, top, chip.width, BAR, Shapes.corner(5), theme.text);
		boolean small = chip.width == 20;
		paint.icon(chip.icon, chip.x + (small ? 5.5F : 7), middle - 4.5F, 9, color, color);
		if (!small) paint.text(chip.label, chip.x + 20, middle, Shapes.TEXT, false, color);
	}

	private String drawCard(Paint paint, Theme theme, Card card, float sink, int mouseX, int mouseY) {
		boolean onPencil = card.own && (card.pencil.chosen() || overTool(card, 2, mouseX, mouseY)), onTrash = card.own && (card.trash.chosen() || overTool(card, 1, mouseX, mouseY));
		float light = card.light.go(onPencil || onTrash || card.stop.chosen() || over(card, mouseX, mouseY)), on = card.on.at(card.inUse.getAsBoolean());
		float x = card.x, y = card.shownY = y(card) + sink, corner = Shapes.corner(6);
		paint.round(x, y, width, height, corner, Theme.alpha(theme.text, 12 + Math.round(10 * light)));
		float middle = y + height - CAPTION / 2F, tools = card.own ? 2 * TOOL + 2 : on > 0 ? 12 : 0;
		if (card.name.equals(naming)) {
			box.write(paint, theme);
		} else {
			String name = paint.fit(card.name, Shapes.SMALL, true, width - 10 - tools);
			float end = paint.text(name, x + 6, middle, Shapes.SMALL, true, theme.text) + 4, room = x + width - 5 - tools - end;
			if (room > 12) paint.text(paint.fit(card.about, Shapes.SMALL, false, room), end, middle, Shapes.SMALL, false, theme.dim);
		}
		if (card.own) {
			paint.icon("pencil", x + width - 2 * TOOL + 0.5F, middle - 4.5F, 9, onPencil ? theme.accent : theme.dim, onPencil ? theme.accent : theme.dim);
			paint.icon("trash", x + width - TOOL + 0.5F, middle - 4.5F, 9, onTrash || card.name.equals(deleting) ? theme.accent : theme.dim, onTrash ? theme.accent : theme.dim);
		}
		// Only now it may end, or the name of a card that is pointed at would tell nothing.
		if (light <= 0.5F) return null;
		return card.name.equals(naming) ? "Type a name and press Enter." : onPencil ? "Gives it another name." : onTrash ? card.name.equals(deleting) ? "Click again to delete it." : "Deletes this look."
				: card.inUse.getAsBoolean() ? "You are using this one." : "Click to use it. Undo brings back what you had.";
	}

	private String drawSlider(Paint paint, Theme theme, int i, int mouseX, int mouseY) {
		Setting.Num s = sliders.get(i);
		float x = sliderX(i), middle = sliderY(i) + SLIDER / 2F, end = x + sliderWidth();
		boolean over = mouseX >= x && mouseX < end && mouseY >= sliderY(i) && mouseY < sliderY(i) + SLIDER, onArrow = over && mouseX >= end - ARROW + 3;
		float light = lights.get(i).go(over || s == dragging || sliderStops.get(i).chosen());
		paint.text(s.name, x + 1, middle, Shapes.TEXT, false, Paint.mix(theme.dim, theme.text, 0.5F + 0.5F * light));
		String number = s == Modules.LOOK.hue ? s.display() : s.display() + "%";
		paint.text(number, x + NUMBER - paint.width(number, Shapes.TEXT, false), middle, Shapes.TEXT, false, theme.text);
		float from = x + LINE, to = end - ARROW;
		Shapes.slider(paint, theme, from, to, middle, (float) s.fraction(), light, true);
		if (s == Modules.LOOK.hue) {
			// The colors themselves, each in one piece.
			int pieces = 24;
			for (int p = 0; p < pieces; p++) paint.rect(from + (to - from) * p / pieces, middle - 1.5F, (to - from) / pieces, 3, new Theme.Own(360.0 * p / pieces, 0.75, 0.9, 0).accent());
			float side = 6.5F + light, at = from + (to - from) * (float) s.fraction();
			paint.round(at - side / 2, middle - side / 2, side, side, side / 2, 0xFFFFFFFF);
		}
		boolean changed = !s.isDefault();
		paint.icon("reset", end - 9, middle - 4, 8, onArrow && changed ? theme.accent : Theme.alpha(theme.dim, changed ? 255 : 90), onArrow && changed ? theme.accent : Theme.alpha(theme.dim, changed ? 255 : 90));
		if (!over && s != dragging && !sliderStops.get(i).chosen()) return null;
		if (onArrow) return changed ? "Puts " + s.name + " back." : null;
		return help(s);
	}

	private static String help(Setting.Num s) {
		var glass = Modules.GLASS;
		return s == glass.darkness ? "How little of the game shows through the menus." : s == glass.shine ? "Light on the edges, and a thin white veil." : s == glass.shadow ? "The shadow around the menus."
				: s == glass.bend ? "How much the edges bend what is behind them, like a drop of water." : s == glass.radius ? "How round the corners are." : s == glass.dim ? "How dark the game around the menus gets."
				: s == Modules.LOOK.hue ? "Your own color. It is used as soon as you move this." : s == Modules.LOOK.strength ? "From gray to full color." : s == Modules.LOOK.brightness ? "How bright your color is. It always stays readable."
				: "How much of your color is in the menus themselves. 0 is black.";
	}

	/** The pictures on the cards and what is on top of them. */
	void drawPictures(Draw draw, Theme theme, float shown) {
		int slot = 0;
		float visible = Paint.screenFade() * shown;
		for (Card card : cards) {
			if (!shows(card)) continue;
			PICTURES.draw(draw, slot++, part + card.name, card.land.get(), card.look.get(), card.colors.get(), card.x, card.shownY, width, height - CAPTION, Shapes.corner(6), visible);
		}
		Paint paint = Paint.on(draw).fade(shown);
		for (Card card : cards) {
			if (!shows(card)) continue;
			float on = card.on.now(), corner = Shapes.corner(6);
			paint.ring(card.x, card.shownY, width, height, corner, Paint.mix(Paint.mix(Theme.alpha(theme.text, 26), Theme.alpha(theme.text, 130), card.light.now()), theme.text, on));
			if (on == 0) continue;
			float side = 9, x = card.x + width - side - 3.5F, y = card.own ? card.shownY + 3.5F : card.shownY + height - CAPTION / 2F - side / 2;
			paint.round(x, y, side, side, 2.5F, Theme.alpha(theme.accent, Math.round(255 * on)));
			paint.icon("check", x + 1.25F, y + 1.25F, side - 2.5F, Theme.alpha(theme.onAccent, Math.round(255 * on)), 0);
		}
		paint.done();
	}

	private boolean over(Card card, double x, double y) {
		return shows(card) && x >= card.x && x < card.x + width && y >= y(card) && y < y(card) + height;
	}

	/** @param fromRight 1 for the trash can, 2 for the pencil */
	private boolean overTool(Card card, int fromRight, double x, double y) {
		float from = card.x + width - fromRight * TOOL - 1;
		return over(card, x, y) && y >= y(card) + height - CAPTION && x >= from && x < from + TOOL;
	}

	boolean clicked(MouseButtonEvent event) {
		double x = event.x(), y = event.y();
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		String asked = deleting;
		deleting = null;
		if (naming != null && !(box.isVisible() && box.isMouseOver(x, y))) named();
		for (Chip chip : parts) {
			if (!chip.over(x, y)) continue;
			chip.run.run();
			return true;
		}
		if (part != Part.SAVED && reset.over(x, y) || save.over(x, y)) {
			(save.over(x, y) ? save : reset).run.run();
			return true;
		}
		for (Card card : cards) {
			if (!over(card, x, y)) continue;
			if (card.own && overTool(card, 1, x, y)) {
				deleting = asked;
				delete(card.name);
			} else if (card.own && overTool(card, 2, x, y)) rename(card.name);
			else card.use.run();
			return true;
		}
		for (int i = 0; i < sliders.size(); i++) {
			if (x < sliderX(i) || x >= sliderX(i) + sliderWidth() || y < sliderY(i) || y >= sliderY(i) + SLIDER) continue;
			Setting.Num s = sliders.get(i);
			if (x >= sliderX(i) + sliderWidth() - ARROW + 3) {
				change(s::reset);
			} else if (x >= sliderX(i) + LINE - 5) {
				dragging = s;
				dragged(x);
			}
			return true;
		}
		return false;
	}

	boolean dragged(double x) {
		if (dragging == null) return false;
		float from = sliderX(sliders.indexOf(dragging)) + LINE;
		dragging.setFraction((x - from) / (sliderWidth() - LINE - ARROW));
		moved(dragging);
		return true;
	}

	/** Who moves a color wants to see it. */
	private void moved(Setting.Num slider) {
		if (part == Part.COLORS) Modules.LOOK.theme.set(Theme.CUSTOM);
	}

	void released() {
		dragging = null;
	}

	private void open(Part next) {
		part = next;
		naming = null;
		menu.themesChanged(true, "");
	}

	private void change(Runnable change) {
		Snapshot done = Snapshot.of(List.of(Modules.LOOK, Modules.GLASS, Modules.MENU_BLUR), change);
		if (done.isEmpty()) return;
		UNDO.push(done);
		if (UNDO.size() > UNDOS) UNDO.removeLast();
		menu.themesChanged(false, "");
	}

	static boolean canUndo() {
		return !UNDO.isEmpty();
	}

	void undo() {
		UNDO.pop().restore();
		menu.themesChanged(false, "");
	}

	private void reset() {
		change(() -> {
			if (part == Part.GLASS) {
				Modules.GLASS.use(GlassLook.Ready.DEFAULT.look);
				return;
			}
			Modules.LOOK.theme.reset();
			sliders.forEach(Setting::reset);
		});
	}

	private void save() {
		String name = Looks.save();
		if (name == null) {
			menu.themesChanged(false, "This look could not be saved");
			return;
		}
		part = Part.SAVED;
		rename(name);
	}

	private void rename(String name) {
		naming = name;
		menu.themesChanged(true, "");
		box.moveCursorToEnd(false);
		box.setHighlightPos(0);
		for (Card card : cards) if (card.name.equals(name)) menu.showRow(Math.clamp(first, card.row - visible + 1, card.row));
		menu.setFocused(box);
	}

	/** Whether the player types a name there. */
	boolean names(GuiEventListener focused) {
		return naming != null && focused == box;
	}

	/** The name is as the player wants it. An empty one or one that is taken changes nothing. */
	void named() {
		if (naming == null) return;
		String next = box.getValue().strip(), before = naming;
		naming = null;
		if (!next.isEmpty()) Looks.rename(before, next);
		menu.themesChanged(true, !next.equals(before) && !next.isEmpty() && Looks.all().containsKey(before) ? "You already have a look with that name" : "");
	}

	private void delete(String name) {
		if (!name.equals(deleting)) {
			deleting = name;
			return;
		}
		deleting = null;
		Looks.delete(name);
		menu.themesChanged(true, "Deleted " + name);
	}

	/** Whether all pictures are there. For tests. */
	static boolean ready() {
		return PICTURES.ready();
	}
}
