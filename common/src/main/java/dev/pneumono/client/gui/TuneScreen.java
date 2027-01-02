package dev.pneumono.client.gui;

import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.tune.AutoTune;
import dev.pneumono.core.Theme;
import dev.pneumono.core.tune.Hardware;
import dev.pneumono.core.tune.Tuner;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * Says in a few words what suits this PC, with the full list behind a button. Undo has its own corner, with and without the
 * list, so that a double click on another button cannot press it.
 */
public final class TuneScreen extends ClientScreen {
	private static final int ROW = 12;
	/** Height of the window without the list. */
	private static final int SMALL = 108;
	/** The same with the buttons below each other. */
	private static final int NARROW = 113;
	private static final int BUTTON_ROW = 22;
	/** The width of the three buttons beside each other. */
	private static final int BUTTONS = 304;

	private final Tuner.Pick pick;
	private final String gpu;
	private final String rest;
	private final String reasons;
	private final String suggested;
	private boolean details;
	private String heading = "";
	private String gpuLine = "";
	private String restLine = "";
	private String reasonsLine = "";
	private List<AutoTune.Line> lines = List.of();
	private double scroll;

	public TuneScreen(Screen parent) {
		this(parent, AutoTune.readHardware());
	}

	/** For a given PC, so that tests do not depend on the one they run on. */
	public TuneScreen(Screen parent, Hardware pc) {
		super(Component.literal("Auto-tune"), parent);
		pick = Tuner.pick(pc);
		gpu = pc.gpu();
		rest = pc.graphicsApi() + ", " + pc.threads() + " threads, " + (pc.ramMb() == 0 ? "" : gb(pc.ramMb()) + " GB memory, ") + gb(pc.gameMemoryMb()) + " GB for Minecraft";
		suggested = "Suits this PC: " + pick.level().label + " settings";
		reasons = String.join(", and ", pick.reasons()) + ".";
	}

	private static String gb(int mb) {
		return String.format(Locale.ROOT, "%.0f", Math.max(1, mb / 1024.0));
	}

	private int left() {
		return Math.max(8, width / 2 - 170);
	}

	private int right() {
		return Math.min(width - 8, width / 2 + 170);
	}

	/** "Force Unicode Font" in a small window leaves so little room that the buttons are below each other, with fewer words and no list. */
	private boolean narrow() {
		return right() - left() < BUTTONS;
	}

	private boolean details() {
		return details && !narrow();
	}

	private int top() {
		return details() ? 5 : Math.max(5, (height - (narrow() ? NARROW : SMALL)) / 2);
	}

	/** Where the text under the card's name starts. The other hardware sits above it while the list is open. */
	private int textTop() {
		return top() + (details() ? 46 : 36);
	}

	private int listTop() {
		return textTop() + 40;
	}

	private int buttonTop() {
		return details() ? height - 28 : top() + (narrow() ? NARROW : SMALL) - 25;
	}

	private int bottom() {
		return buttonTop() - 6;
	}

	@Override
	protected void build() {
		boolean tuned = AutoTune.tuned();
		boolean lowEnd = AutoTune.lowEnd();
		boolean changed = tuned || lowEnd;
		lines = changed ? AutoTune.changed() : AutoTune.planned(pick.level());
		String count = lines.size() + (lines.size() == 1 ? " setting" : " settings");
		if (lowEnd) heading = "Low-end mode turned down " + count + ".";
		else if (tuned) heading = "Auto-tune turned down " + count + ".";
		else if (lines.isEmpty()) heading = "Your settings already suit it.";
		else heading = "It would turn down " + count + ".";
		clampScroll();
		gpuLine = fit(gpu);
		restLine = fit(rest);
		reasonsLine = fit(reasons);

		int y = buttonTop();
		boolean narrow = narrow(), list = details();
		int full = right() - left();
		button("Low-end mode: " + (lowEnd ? "On" : "Off"), left(), narrow ? y - BUTTON_ROW : y, narrow ? full : 108, 20, () -> AutoTune.setLowEnd(!lowEnd));
		if (!changed && !lines.isEmpty()) {
			Button use = button("Use these settings", narrow ? left() : left() + 112, narrow ? y - 2 * BUTTON_ROW : y, narrow ? full : 108, 20, () -> AutoTune.tune(pick.level()));
			ButtonLook.set(use, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
		}
		int close = narrow ? full : 80;
		Button done = addRenderableWidget(Button.builder(Component.literal(changed || lines.isEmpty() ? "Done" : "Not now"), b -> onClose()).bounds(right() - close, y, close, 20).build());
		if (changed || lines.isEmpty()) ButtonLook.set(done, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
		if (!narrow) button(list ? "Hide details" : "Details", right() - 72, top() + 4, 72, 16, () -> details = !details);
		if (changed) button("Undo everything", list ? right() - 172 : right() - 96, list || narrow ? top() + 4 : textTop() + 20, 96, 16, AutoTune::undoAll);
	}

	private Button button(String label, int x, int y, int width, int height, Runnable action) {
		return addRenderableWidget(Button.builder(Component.literal(label), b -> {
			action.run();
			scroll = 0;
			rebuildWidgets();
		}).bounds(x, y, width, height).build());
	}

	/** The HUD would show around the window and through its text. */
	@Override
	public boolean hidesHud() {
		return true;
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, Theme.current(), left() - 8, top(), right() - left() + 16, buttonTop() + 27 - top());
		paint.done();
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		boolean narrow = narrow();
		// "Undo everything" needs the room.
		if (!narrow) paint.icon("boost", left(), top() + 7, 10, theme.accent, theme.text);
		paint.text("Auto-tune", narrow ? left() : left() + 14, top() + 12, Shapes.HEADING, true, theme.text);
		if (narrow) {
			Shapes.line(paint, suggested, left(), top() + 23, theme.accent);
			Shapes.line(paint, heading, left(), top() + 33, theme.text);
			paint.done();
			return;
		}
		Shapes.line(paint, gpuLine, left(), top() + 22, theme.text);
		if (details) Shapes.line(paint, restLine, left(), top() + 33, theme.dim);
		Shapes.line(paint, suggested, left(), textTop(), theme.accent);
		Shapes.line(paint, reasonsLine, left(), textTop() + 11, theme.dim);
		Shapes.line(paint, heading, left(), textTop() + 24, theme.text);
		int track = bottom() - listTop();
		if (details && maxScroll() > 0) {
			float all = lines.size() * ROW, from = (float) (scroll / all);
			Shapes.scrollBar(paint, theme, right() + 3, listTop(), track, from, from + track / all);
		}
		paint.done();
		if (!details) return;
		draw.clip(left(), listTop(), right(), bottom());
		paint = Paint.on(draw);
		int y = listTop() - (int) scroll;
		for (AutoTune.Line line : lines) {
			if (y > listTop() - ROW && y < bottom()) {
				paint.round(left(), y, right() - left(), ROW - 1, 3, Theme.alpha(theme.text, 14));
				float middle = y + (ROW - 1) / 2F;
				paint.text(line.name(), left() + 5, middle, Shapes.TEXT, false, theme.text);
				paint.text(line.after(), right() - 5 - paint.width(line.after(), Shapes.TEXT, false), middle, Shapes.TEXT, false, theme.accent);
				paint.text(line.before(), left() + 170, middle, Shapes.TEXT, false, theme.dim);
			}
			y += ROW;
		}
		paint.done();
		draw.unclip();
	}

	private int maxScroll() {
		return Math.max(0, lines.size() * ROW - (bottom() - listTop()));
	}

	private void clampScroll() {
		scroll = Math.clamp(scroll, 0.0, (double) maxScroll());
	}

	private String fit(String text) {
		return Paint.fit(text, Shapes.TEXT, false, right() - left(), dots());
	}

	@Override
	protected boolean scrolled(double x, double y, double scrollX, double scrollY) {
		scroll -= scrollY * ROW;
		clampScroll();
		return true;
	}
}
