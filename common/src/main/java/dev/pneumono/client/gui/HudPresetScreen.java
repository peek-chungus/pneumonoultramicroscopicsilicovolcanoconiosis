package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudPosition.Anchor;
import dev.pneumono.core.HudPreset;
import dev.pneumono.core.PresetStore;
import dev.pneumono.core.Theme;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pick a HUD layout, or share one as text. A pasted layout is shown first and only used when the player says so. */
public final class HudPresetScreen extends ClientScreen {
	private static final int TOP = 32;
	private static final int ROW = 15;
	private static final int LIST = 104;
	private static final String NO_NAME = "Type a name first";

	private record Entry(String name, HudPreset preset, boolean saved) {}

	private static final PresetStore STORE = new PresetStore(FabricLoader.getInstance().getConfigDir().resolve("pneumono-presets.json"));

	private final List<Entry> entries = new ArrayList<>();
	/** Stays in the list until the game closes, so a friend's code is not lost by leaving the screen. */
	private static Entry pasted;
	private Entry selected;
	private final HudRenderer preview = new HudRenderer();
	private KeyStop list;
	private final Motion nameLight = new Motion();
	/** Where the chosen layout is in the list. */
	private final Motion chosenTop = new Motion();
	private SmoothBox name;
	private Button delete;
	private Button use;
	private Button undo;
	/** Whether the selected layout is already the player's HUD. */
	private boolean inUse = true;
	/** What Delete or Save asked about. Pressing the same button again does it. */
	private String confirming = "";
	private String typed = "";
	private boolean enterHeld;
	private double scroll;
	private String message = "";

	public HudPresetScreen(Screen parent) {
		super(Component.literal("HUD presets"), parent);
		try {
			STORE.load();
		} catch (IOException e) {
			PneumonoClient.LOGGER.warn("HUD presets", e);
			message = "Your saved presets could not be read";
		}
		fill();
		selected = entries.getFirst();
	}

	/** The ready-made layouts. Their boxes stay apart even in the launcher's small window. */
	public static Map<String, HudPreset> builtIn() {
		Map<String, HudPreset> presets = new LinkedHashMap<>();
		presets.put("Starter", HudPreset.defaults(Modules.HUD));
		presets.put("Clean", HudPreset.defaults(Modules.HUD, "fps", "sprint_status").with("fps", Anchor.START, Anchor.START, 4, 4, 100, false));
		presets.put("PvP", HudPreset.defaults(Modules.HUD, "fps", "cps", "ping", "keystrokes", "sprint_status"));
		presets.put("Explorer", HudPreset.defaults(Modules.HUD, "coordinates", "clock", "sprint_status")
				.with("coordinates", Anchor.START, Anchor.START, 4, 4, 100, true)
				.with("clock", Anchor.START, Anchor.START, 4, 31, 100, true));
		return presets;
	}

	private void fill() {
		entries.clear();
		HudPreset now = HudPreset.of(Modules.HUD);
		entries.add(new Entry("Your HUD now", now, false));
		builtIn().forEach((name, preset) -> entries.add(new Entry(name, preset, false)));
		// One from before a box existed leaves that box as it is.
		STORE.all().forEach((name, preset) -> entries.add(new Entry(name, preset.over(now), true)));
		if (pasted != null) entries.add(pasted);
	}

	private int left() {
		return Math.max(8, width / 2 - 200);
	}

	private int right() {
		return Math.min(width - 8, width / 2 + 200);
	}

	private int bottom() {
		return height - 56;
	}

	private int nameTop() {
		return height - 50;
	}

	@Override
	public boolean hidesHud() {
		return true;
	}

	@Override
	protected void build() {
		list = addRenderableWidget(new KeyStop(left(), TOP, LIST, bottom() - TOP, () -> selected.name + (inUse ? ", in use" : ""), this::listKey));
		int y = nameTop();
		name = new SmoothBox(left() + 7, y + 5, LIST - 14, 10, dots(), "Preset name");
		name.setMaxLength(24);
		name.setValue(typed);
		name.setResponder(text -> {
			typed = text;
			confirming = "";
			if (message.equals(NO_NAME)) message = "";
		});
		addRenderableWidget(name);
		int x = left() + LIST + 4;
		int w = (right() - x + 4) / 3 - 4;
		button("Save", x, y, w, this::save);
		button("Copy code", x + w + 4, y, w, this::copy);
		button("Paste code", x + 2 * (w + 4), y, w, this::paste);
		y += 23;
		delete = button("Delete", left(), y, LIST, this::delete);
		use = button("Use this", x, y, w, this::use);
		ButtonLook.set(use, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
		undo = button("Undo", x + w + 4, y, w, this::undo);
		button("Done", x + 2 * (w + 4), y, w, this::onClose);
		refreshButtons();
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

	private void refreshButtons() {
		HudPreset now = HudPreset.of(Modules.HUD);
		inUse = !selected.preset.changes(now);
		delete.active = selected.saved;
		use.active = !inUse;
		undo.active = STORE.canUndo(now);
	}

	private Button button(String label, int x, int y, int w, Runnable action) {
		return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
	}

	private void select(Entry entry) {
		selected = entry;
		message = "";
		confirming = "";
		refreshButtons();
	}

	/** Up and down pick a layout, and Enter uses it. At the end of the list, they go on to the buttons. */
	private boolean listKey(KeyEvent event) {
		if (event.isSelection()) {
			use();
			return true;
		}
		int next = entries.indexOf(selected) + (event.isDown() ? 1 : event.isUp() ? -1 : entries.size());
		if (next < 0 || next >= entries.size()) return false;
		select(entries.get(next));
		scrollTo(selected);
		return true;
	}

	private void scrollTo(Entry entry) {
		int top = entries.indexOf(entry) * ROW;
		scroll = Math.clamp(scroll, Math.max(0, top + ROW - (bottom() - TOP)), top);
	}

	private void use() {
		HudPreset before = HudPreset.of(Modules.HUD);
		if (!selected.preset.changes(before)) return;
		try {
			STORE.remember(before);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save the HUD to go back to", e);
		}
		selected.preset.apply(Modules.HUD);
		PneumonoClient.save();
		message = "Now using " + selected.name;
		refreshCurrent();
	}

	private void undo() {
		try {
			HudPreset back = STORE.undo(HudPreset.of(Modules.HUD));
			if (back == null) return;
			back.apply(Modules.HUD);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save HUD presets", e);
			message = "Could not save the file";
			return;
		}
		PneumonoClient.save();
		refreshCurrent();
		select(entries.getFirst());
		message = "Back to the HUD you had";
	}

	private void refreshCurrent() {
		boolean onCurrent = selected == entries.getFirst();
		entries.set(0, new Entry("Your HUD now", HudPreset.of(Modules.HUD), false));
		if (onCurrent) selected = entries.getFirst();
		refreshButtons();
	}

	private void copy() {
		minecraft.keyboardHandler.setClipboard(selected.preset.code());
		message = "Copied. Send it to a friend";
	}

	private void paste() {
		try {
			HudPreset preset = HudPreset.parse(minecraft.keyboardHandler.getClipboard());
			long unknown = preset.boxes().stream().filter(b -> Modules.HUD.stream().noneMatch(m -> m.id.equals(b.id()))).count();
			pasted = new Entry("Pasted HUD", preset.over(HudPreset.of(Modules.HUD)), false);
			fill();
			scroll = entries.size() * ROW;
			select(pasted);
			message = unknown == 0 ? "Only a preview. Press Use this to get it" : "Only a preview. Some boxes need a newer client";
		} catch (IllegalArgumentException e) {
			message = e.getMessage();
		}
	}

	private void save() {
		String wanted = typed.strip();
		if (wanted.isEmpty()) {
			message = NO_NAME;
			setFocused(name);
			return;
		}
		HudPreset shown = selected.preset;
		HudPreset old = STORE.all().get(wanted);
		if (old != null && !old.equals(shown) && !confirming.equals("save " + wanted)) {
			confirming = "save " + wanted;
			message = "Press Save again to replace it";
			return;
		}
		store(() -> STORE.put(wanted, shown), "Saved " + wanted);
		entries.stream().filter(e -> e.saved && e.name.equals(wanted)).findFirst().ifPresent(e -> {
			String done = message;
			select(e);
			message = done;
			scrollTo(e);
		});
	}

	private void delete() {
		String gone = selected.name;
		if (!confirming.equals("delete " + gone)) {
			confirming = "delete " + gone;
			message = "Press Delete again to delete it";
			return;
		}
		store(() -> STORE.remove(gone), "Deleted " + gone);
		String done = message;
		select(entries.getFirst());
		message = done;
	}

	private interface Change {
		void run() throws IOException;
	}

	private void store(Change change, String done) {
		try {
			change.run();
			message = done;
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save HUD presets", e);
			message = "Could not save the file";
		}
		fill();
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, theme, left() - 8, 4, right() - left() + 16, height - 6);
		boolean over = mouseX >= left() && mouseX < left() + LIST && mouseY >= nameTop() && mouseY < nameTop() + 20;
		Shapes.field(paint, theme, left(), nameTop(), LIST, 20, nameLight.go(over || getFocused() == name));
		paint.done();
	}

	private void clampScroll() {
		scroll = Math.clamp(scroll, 0.0, Math.max(0, entries.size() * ROW - (bottom() - TOP)));
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		paint.icon("hud", left(), 12, 11, theme.accent, theme.text);
		paint.text("HUD presets", left() + 15, 17.5F, Shapes.HEADING, true, theme.text);
		if (typed.isEmpty()) paint.text("Name", name.getX() + 2, name.getY() + 5, Shapes.TEXT, false, theme.dim);
		name.write(paint, theme);
		clampScroll();
		int track = bottom() - TOP;
		float content = entries.size() * ROW;
		if (content > track) Shapes.scrollBar(paint, theme, left() + LIST + 1, TOP, track, (float) scroll / content, ((float) scroll + track) / content);
		paint.done();
		draw.clip(left(), TOP, left() + LIST, bottom());
		paint = Paint.on(draw);
		float top = TOP + chosenTop.follow(entries.indexOf(selected) * ROW) - (int) scroll;
		paint.round(left(), top, LIST, ROW - 1, 4, theme.accent);
		if (list.chosen()) paint.ring(left(), top, LIST, ROW - 1, 4, theme.text);
		for (int i = 0; i < entries.size(); i++) {
			Entry entry = entries.get(i);
			int y = TOP + i * ROW - (int) scroll;
			if (entry != selected && entry == at(mouseX, mouseY)) paint.round(left(), y, LIST, ROW - 1, 4, Theme.alpha(theme.text, 22));
			paint.text(paint.fit(entry.name, Shapes.TEXT, false, LIST - 12), left() + 7, y + (ROW - 1) / 2F, Shapes.TEXT, false, entry == selected ? theme.onAccent : theme.text);
		}
		paint.done();
		draw.unclip();
		drawPreview(draw, theme);
		if (message.isEmpty()) return;
		// Next to the title, so that it covers nothing. In a very narrow window it does not fit there.
		paint = Paint.on(draw);
		float half = Shapes.bannerWidth(message, dots()) / 2;
		if (2 * half <= right() - left() - 15 - paint.width("HUD presets", Shapes.HEADING, true) - 8) Shapes.banner(paint, theme, message, right() - half, 18);
		else Shapes.banner(paint, theme, message, width / 2F, bottom() - 12);
		paint.done();
	}

	/** The real HUD boxes, shrunk, in the places this preset would put them. */
	private void drawPreview(Draw draw, Theme theme) {
		int areaLeft = left() + LIST + 4;
		float shrink = Math.min((right() - areaLeft) / (float) width, (bottom() - TOP) / (float) height);
		int w = (int) (width * shrink);
		int h = (int) (height * shrink);
		int x = areaLeft + (right() - areaLeft - w) / 2;
		int y = TOP + (bottom() - TOP - h) / 2;
		Paint paint = Paint.on(draw);
		paint.round(x, y, w, h, 5, theme.skyMiddle, theme.ridge);
		paint.ring(x, y, w, h, 5, Theme.alpha(theme.text, 60));
		paint.done();
		draw.clip(x, y, x + w, y + h);
		draw.push(x, y, shrink);
		// The hotbar, so it is clear what a box would cover.
		int hotbar = Math.round(91 / Game.uiScale());
		draw.fill(width / 2 - hotbar, height - Math.round(22 / Game.uiScale()), width / 2 + hotbar, height, 0x90000000);
		preview.draw(draw, width, height, selected.preset);
		draw.pop();
		draw.unclip();
	}

	private Entry at(double x, double y) {
		if (x < left() || x >= left() + LIST || y < TOP || y >= bottom()) return null;
		int i = (int) (y - TOP + scroll) / ROW;
		return i < entries.size() ? entries.get(i) : null;
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		// The box around the name is bigger than the line of text in it.
		if (event.x() >= left() && event.x() < left() + LIST && event.y() >= nameTop() && event.y() < nameTop() + 20 && !name.isMouseOver(event.x(), event.y())) {
			setFocused(name);
			return true;
		}
		Entry entry = event.button() == InputConstants.MOUSE_BUTTON_LEFT ? at(event.x(), event.y()) : null;
		if (entry == null) {
			boolean done = super.clicked(event, doubleClick);
			// The game gives the keyboard to the clicked button last of all.
			if (message.equals(NO_NAME)) setFocused(name);
			return done;
		}
		// The game also calls two quick clicks on different rows a double click.
		boolean again = entry.equals(selected);
		select(entry);
		if (doubleClick && again) use();
		return true;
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
		scroll -= scrollY * ROW;
		clampScroll();
		return true;
	}
}
