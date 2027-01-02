package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.Presets;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudPreset;
import dev.pneumono.core.Setup;
import dev.pneumono.core.Theme;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** One setup: what it would change, where its HUD boxes are, and its code to send to a friend. Nothing changes until the player says so. */
public final class PresetScreen extends ClientScreen {
	private static final int ROW = 12;
	private static final int HIGHEST = 268;
	private static final String SAVE = "Save your setup";
	private static final String NO_NAME = "Type a name first";
	private static final int LONGEST_NAME = 24;

	/** @param strong whether this switches something on */
	private record Line(String text, boolean strong) {}

	private final String title;
	private final Setup setup;
	private boolean saved;
	private final HudRenderer preview = new HudRenderer();
	private HudPreset hud;
	private List<Line> lines = List.of();
	private KeyStop list;
	private final Motion nameLight = new Motion();
	private SmoothBox name;
	private Button use;
	private Button undo;
	/** What Delete or Save asked about. Pressing the same button again does it. */
	private String confirming = "";
	private String typed = "";
	private boolean enterHeld;
	private int firstLine;
	private String message = "";

	/**
	 * @param title how it is called, or nothing for what the player has now and wants to keep
	 * @param saved whether the player saved it under that name
	 */
	public PresetScreen(Screen parent, String title, Setup setup, boolean saved) {
		super(Component.literal(title.isEmpty() ? SAVE : title), parent);
		this.title = getTitle().getString();
		this.setup = setup;
		this.saved = saved;
		if (saved) typed = title;
	}

	private int left() {
		return Math.max(8, width / 2 - 200);
	}

	private int right() {
		return Math.min(width - 8, width / 2 + 200);
	}

	/** How wide the list and everything under it is. */
	private int listWidth() {
		return Math.min(150, (right() - left()) * 2 / 5);
	}

	private int panelHeight() {
		return Math.min(height - 8, HIGHEST);
	}

	private int panelTop() {
		return (height - panelHeight()) / 2;
	}

	private int top() {
		return panelTop() + 28;
	}

	private int bottom() {
		return panelTop() + panelHeight() - 58;
	}

	private int nameTop() {
		return bottom() + 6;
	}

	private int shownLines() {
		return (bottom() - top()) / ROW;
	}

	@Override
	public boolean hidesHud() {
		return true;
	}

	@Override
	protected void build() {
		list = addRenderableWidget(new KeyStop(left(), top(), listWidth(), bottom() - top(), () -> String.join(", ", lines.stream().map(Line::text).toList()), this::listKey));
		int y = nameTop();
		name = new SmoothBox(left() + 7, y + 5, listWidth() - 14, 10, dots(), "Preset name");
		name.setMaxLength(LONGEST_NAME);
		name.setValue(typed);
		name.setResponder(text -> {
			typed = text;
			confirming = "";
			if (message.equals(NO_NAME)) message = "";
		});
		addRenderableWidget(name);
		int x = left() + listWidth() + 4;
		int w = (right() - x + 4) / 3 - 4;
		Button save = button("Save", x, y, w, this::save);
		if (title.equals(SAVE)) ButtonLook.set(save, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
		button("Copy code", x + w + 4, y, w, this::copy);
		undo = button("Undo", x + 2 * (w + 4), y, w, () -> {
			Presets.undo();
			refresh();
			message = "Back to what you had";
		});
		y += 23;
		// The ones that the player did not save have nothing to delete.
		Game.show(button("Delete", left(), y, listWidth(), this::delete), saved);
		use = button("Use this", x, y, 2 * w + 4, () -> {
			Presets.use(setup);
			refresh();
			message = "Now in use";
		});
		ButtonLook.set(use, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
		button("Done", x + 2 * (w + 4), y, w, this::onClose);
		refresh();
	}

	@Override
	protected void setInitialFocus() {
		if (title.equals(SAVE)) setFocused(name);
		else super.setInitialFocus();
	}

	/** A new window size makes new widgets. Typing goes on where it was. */
	@Override
	protected void repositionElements() {
		boolean typing = name != null && getFocused() == name;
		int cursor = typing ? name.getCursorPosition() : 0;
		super.repositionElements();
		if (!typing) return;
		setFocused(name);
		name.moveCursorTo(cursor, false);
	}

	private Button button(String label, int x, int y, int w, Runnable action) {
		return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
	}

	/** After something was changed. */
	private void refresh() {
		List<Setup.Change> changes = setup.changes(Modules.ALL);
		hud = setup.hud(Modules.HUD);
		Game.show(use, !changes.isEmpty());
		Game.show(undo, Presets.canUndo());
		List<Line> on = new ArrayList<>(), off = new ArrayList<>(), rest = new ArrayList<>();
		for (Setup.Change c : changes) {
			if (c.isSwitch()) (c.to().equals("On") ? on : off).add(new Line(c.feature().name + (c.to().equals("On") ? " on" : " off"), c.to().equals("On")));
			else rest.add(new Line(c.setting() == null ? c.feature().name + " moves" : c.feature().name + ": " + c.setting().name + " " + c.to(), false));
		}
		on.addAll(off);
		on.addAll(rest);
		if (on.isEmpty()) on.add(new Line("This is how you have it now", false));
		int unknown = setup.unknown(Modules.ALL);
		if (unknown > 0) on.add(new Line(unknown + (unknown == 1 ? " thing that" : " things that") + " you don't have here", false));
		lines = on;
		scrollTo(firstLine);
	}

	private void scrollTo(int line) {
		firstLine = Math.clamp(line, 0, Math.max(0, lines.size() - shownLines()));
	}

	/** At the ends of the list, the keys go on to the buttons. */
	private boolean listKey(KeyEvent event) {
		int was = firstLine;
		scrollTo(firstLine + (event.isDown() ? 1 : event.isUp() ? -1 : 0));
		return firstLine != was;
	}

	private void copy() {
		minecraft.keyboardHandler.setClipboard(setup.code());
		message = "Copied. Send it to a friend";
	}

	private void save() {
		String wanted = typed.strip();
		if (wanted.isEmpty()) {
			message = NO_NAME;
			setFocused(name);
			return;
		}
		Setup old = Presets.saved(wanted);
		if (old != null && !old.equals(setup) && !confirming.equals("save " + wanted)) {
			confirming = "save " + wanted;
			message = "Press Save again to replace it";
			return;
		}
		store(() -> Presets.save(wanted, setup), "Saved " + wanted);
	}

	private void delete() {
		if (!confirming.equals("delete")) {
			confirming = "delete";
			message = "Press Delete again to delete it";
			return;
		}
		if (store(() -> Presets.delete(title), "")) onClose();
	}

	private interface Change {
		void run() throws IOException;
	}

	private boolean store(Change change, String done) {
		try {
			change.run();
			message = done;
			return true;
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save the presets", e);
			message = "Could not save the file";
			return false;
		}
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	private boolean overName(double x, double y) {
		return x >= left() && x < left() + listWidth() && y >= nameTop() && y < nameTop() + 20;
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, theme, left() - 8, panelTop(), right() - left() + 16, panelHeight());
		Shapes.field(paint, theme, left(), nameTop(), listWidth(), 20, nameLight.go(overName(mouseX, mouseY) || getFocused() == name));
		paint.done();
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		paint.icon("presets", left(), panelTop() + 8, 11, theme.accent, theme.text);
		paint.text(title, left() + 15, panelTop() + 13.5F, Shapes.HEADING, true, theme.text);
		if (typed.isEmpty()) paint.text("Name", name.getX() + 2, name.getY() + 5, Shapes.TEXT, false, theme.dim);
		name.write(paint, theme);
		int shown = shownLines();
		for (int i = firstLine; i < Math.min(lines.size(), firstLine + shown); i++) {
			Line line = lines.get(i);
			paint.text(paint.fit(line.text, Shapes.TEXT, false, listWidth() - 14), left() + 4, top() + (i - firstLine) * ROW + ROW / 2F, Shapes.TEXT, false, line.strong ? theme.accent : theme.text);
		}
		if (list.chosen()) paint.ring(left(), top(), listWidth() - 4, bottom() - top(), 4, theme.text);
		if (lines.size() > shown) Shapes.scrollBar(paint, theme, left() + listWidth() - 6, top(), bottom() - top(), firstLine / (float) lines.size(), (firstLine + shown) / (float) lines.size());
		paint.done();
		drawPreview(draw, theme);
		if (message.isEmpty()) return;
		// Next to the title, so that it covers nothing. In a very narrow window it does not fit there.
		paint = Paint.on(draw);
		float half = Shapes.bannerWidth(message, dots()) / 2;
		if (2 * half <= right() - left() - 15 - paint.width(title, Shapes.HEADING, true) - 8) Shapes.banner(paint, theme, message, right() - half, panelTop() + 14);
		else Shapes.banner(paint, theme, message, width / 2F, bottom() - 12);
		paint.done();
	}

	/** The real HUD boxes, shrunk, in the places this setup would put them. */
	private void drawPreview(Draw draw, Theme theme) {
		int areaLeft = left() + listWidth() + 4;
		float shrink = Math.min((right() - areaLeft) / (float) width, (bottom() - top()) / (float) height);
		int w = (int) (width * shrink);
		int h = (int) (height * shrink);
		int x = areaLeft + (right() - areaLeft - w) / 2;
		int y = top() + (bottom() - top() - h) / 2;
		Paint paint = Paint.on(draw);
		Shapes.view(paint, theme, x, y, w, h, 5);
		paint.ring(x, y, w, h, 5, Theme.alpha(theme.text, 60));
		paint.done();
		if (Paint.screenFade() < 0.6F) return;
		draw.clip(x, y, x + w, y + h);
		draw.push(x, y, shrink);
		drawHotbar(draw, width, height);
		preview.draw(draw, width, height, hud);
		draw.pop();
		draw.unclip();
	}

	/** So it is clear what a box would cover. */
	static void drawHotbar(Draw draw, int width, int height) {
		int half = Math.round(91 / Game.uiScale());
		draw.fill(width / 2 - half, height - Math.round(22 / Game.uiScale()), width / 2 + half, height, 0x90000000);
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		// The box around the name is bigger than the line of text in it.
		if (overName(event.x(), event.y()) && !name.isMouseOver(event.x(), event.y())) {
			setFocused(name);
			return true;
		}
		boolean done = super.clicked(event, doubleClick);
		// The game gives the keyboard to the clicked button last of all.
		if (message.equals(NO_NAME)) setFocused(name);
		return done;
	}

	/** Enter saves what has just got its name. A held key repeats, and that must not replace a preset. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (getFocused() != name || !event.isConfirmation()) return super.keyPressed(event);
		if (!enterHeld) save();
		enterHeld = true;
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (event.isConfirmation()) enterHeld = false;
		return super.keyReleased(event);
	}

	@Override
	protected boolean scrolled(double x, double y, double scrollX, double scrollY) {
		scrollTo(firstLine - (int) Math.signum(scrollY));
		return true;
	}
}
