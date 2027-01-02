package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.shots.Shot;
import dev.pneumono.client.shots.ShotCopy;
import dev.pneumono.client.shots.ShotPictures;
import dev.pneumono.client.shots.Shots;
import dev.pneumono.core.Theme;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** All screenshots, the newest first. Small buttons come up on the one under the mouse, and a click opens it in {@link ScreenshotViewScreen}. */
public final class ScreenshotScreen extends ClientScreen {
	private static final int MARGIN = 14, PAD = 10, HEAD = 34, FOOT = 10, GAP = 7, BUTTON = 16;
	private static final float SIDE = 15, CORNER = 5, CAPTION = 14;
	private static final int BEST_WIDTH = 132, MOST_COLUMNS = 6;
	/** Remembered until the game closes. */
	private static boolean onlyFavorites;

	private List<Shot> shots = List.of();
	private int version = -1;
	private int columns = 1;
	private float cell = 1;
	private float row = 1;
	private float scroll;
	private final Motion scrolling = new Motion();
	private float shownScroll;
	private boolean dragging;
	/** Chosen with the keyboard, or -1. */
	private int chosen = -1;
	/** The one that the next click on its bin deletes. */
	private Shot sure;
	private Shot said;
	private String saying = "";
	private long sayingUntil;
	private final Map<Shot, Motion> lights = new HashMap<>();
	private final Motion[] tools = {new Motion(), new Motion(), new Motion()};
	private Button all;
	private Button favorites;
	private final Map<Shot, String> dates = new HashMap<>();
	private String count = "";
	/** What it says while there are none. */
	private String nothing = "";
	private boolean found;

	public ScreenshotScreen(Screen parent) {
		super(Component.literal("Screenshots"), parent);
		ScreenshotPopup.close();
		Shots.look();
	}

	@Override
	protected int neededWidth() {
		return 330;
	}

	@Override
	protected int neededHeight() {
		return 150;
	}

	private int left() {
		return MARGIN + PAD;
	}

	private int right() {
		return width - MARGIN - PAD;
	}

	private int top() {
		return 6 + HEAD;
	}

	private int bottom() {
		return height - 6 - FOOT;
	}

	@Override
	protected void build() {
		columns = Math.clamp(Math.round((right() - left()) / (float) BEST_WIDTH), 2, MOST_COLUMNS);
		cell = (right() - left() - GAP * (columns - 1)) / (float) columns;
		row = cell * 9 / 16 + GAP;
		int y = 6 + (HEAD - BUTTON) / 2, x = left() + 84;
		all = addRenderableWidget(Button.builder(Component.literal("All"), b -> filter(false)).bounds(x, y, 34, BUTTON).build());
		favorites = addRenderableWidget(Button.builder(Component.literal("Favorites"), b -> filter(true)).bounds(x + 38, y, 56, BUTTON).build());
		addRenderableWidget(Button.builder(Component.literal("Open folder"), b -> openFolder()).bounds(right() - 44 - 4 - 64, y, 64, BUTTON).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(right() - 44, y, 44, BUTTON).build());
		tabs();
		refresh();
	}

	private void tabs() {
		ButtonLook.set(all, new ButtonLook(onlyFavorites ? ButtonLook.Kind.PLAIN : ButtonLook.Kind.MAIN, null, null));
		ButtonLook.set(favorites, new ButtonLook(onlyFavorites ? ButtonLook.Kind.MAIN : ButtonLook.Kind.PLAIN, null, null));
	}

	private void filter(boolean only) {
		onlyFavorites = only;
		scroll = 0;
		chosen = -1;
		tabs();
		version = -1;
		refresh();
	}

	static void openFolder() {
		try {
			// There is none before the first screenshot.
			Files.createDirectories(Shots.folder());
			Game.openFolder(Shots.folder());
		} catch (IOException e) {
			PneumonoClient.LOGGER.warn("Could not open the folder with the screenshots", e);
		}
	}

	private void refresh() {
		if (version == Shots.version() && found == Shots.found()) return;
		found = Shots.found();
		version = Shots.version();
		Shot was = chosen >= 0 && chosen < shots.size() ? shots.get(chosen) : null;
		shots = onlyFavorites ? Shots.all().stream().filter(Shots::favorite).toList() : Shots.all();
		int same = ShotArt.find(shots, was);
		chosen = same >= 0 ? same : Math.min(chosen, shots.size() - 1);
		lights.keySet().retainAll(shots);
		dates.keySet().retainAll(shots);
		count = shots.isEmpty() ? "" : Integer.toString(shots.size());
		nothing = onlyFavorites && !Shots.all().isEmpty() ? "No favorites yet. Click the star on a picture" : found ? "No screenshots yet. Take one with " + minecraft.options.keyScreenshot.getTranslatedKeyMessage().getString() : "";
		scroll = Math.clamp(scroll, 0, most());
	}

	/** What {@link ScreenshotViewScreen} goes through. */
	List<Shot> shots() {
		refresh();
		return shots;
	}

	/** Back from the large picture: that one is in view and chosen. */
	void choose(Shot shot) {
		refresh();
		chosen = ShotArt.find(shots, shot);
		if (chosen >= 0) reveal(chosen);
	}

	private float view() {
		return bottom() - top();
	}

	private float most() {
		return Math.max(0, (shots.size() + columns - 1) / columns * row - GAP - view());
	}

	private void reveal(int i) {
		if (row <= 0) return;
		// In a low and wide window one picture can be higher than the list, and then its top shows.
		float y = i / columns * row, least = Math.min(y, y + row - GAP - view());
		scroll = Math.clamp(Math.clamp(scroll, least, y), 0, most());
	}

	private float x(int i) {
		return left() + i % columns * (cell + GAP);
	}

	private float y(int i) {
		return top() + i / columns * row - shownScroll;
	}

	private int at(double x, double y) {
		if (y < top() || y >= bottom() || x < left() || x >= right()) return -1;
		int column = (int) ((x - left()) / (cell + GAP)), line = (int) ((y - top() + shownScroll) / row), i = line * columns + column;
		if (column >= columns || i >= shots.size() || x >= x(i) + cell || y >= y(i) + row - GAP) return -1;
		return i;
	}

	private float toolX(int i, ShotArt.Tool tool) {
		return x(i) + cell - 4 - (ShotArt.TOOLS.length - tool.ordinal()) * (SIDE + 3) + 3;
	}

	private ShotArt.Tool toolAt(int i, double x, double y) {
		if (i < 0 || y < y(i) + 4 || y >= y(i) + 4 + SIDE) return null;
		for (ShotArt.Tool tool : ShotArt.TOOLS) if (x >= toolX(i, tool) && x < toolX(i, tool) + SIDE) return tool;
		return null;
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		refresh();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, Theme.current(), MARGIN, 6, width - 2 * MARGIN, height - 12);
		paint.done();
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		ShotPictures.frame();
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		float middle = 6 + HEAD / 2F;
		paint.icon("screenshots", left(), middle - 6, 12, theme.accent, theme.text);
		paint.text("Screenshots", left() + 16, middle, Shapes.HEADING, true, theme.text);
		paint.text(count, left() + 84 + 38 + 56 + 8, middle, Shapes.TEXT, false, theme.dim);
		if (shots.isEmpty()) {
			paint.icon(onlyFavorites ? "favorites" : "screenshots", width / 2F - 12, height / 2F - 20, 24, Theme.alpha(theme.text, 70), Theme.alpha(theme.text, 70));
			paint.centered(nothing, width / 2F, height / 2F + 16, Shapes.TEXT, false, theme.dim);
		}
		paint.done();
		shownScroll = scrolling.follow(scroll);
		int over = dragging ? -1 : at(mouseX, mouseY);
		if (sure != null && (over < 0 || !shots.get(over).equals(sure)) && (chosen < 0 || !shots.get(chosen).equals(sure))) sure = null;
		int from = Math.max(0, (int) (shownScroll / row)) * columns, to = Math.min(shots.size(), ((int) ((shownScroll + view()) / row) + 1) * columns);
		draw.clip(MARGIN, top(), width - MARGIN, bottom());
		float dots = draw.dots();
		paint = Paint.on(draw);
		for (int i = from; i < to; i++) paint.round(x(i), y(i), cell, row - GAP, CORNER, Theme.alpha(theme.text, 16));
		paint.done();
		for (int i = from; i < to; i++) ShotArt.draw(draw, ShotArt.picture(shots.get(i), cell, row - GAP, dots), x(i), y(i), cell, row - GAP, CORNER, Paint.screenFade());
		paint = Paint.on(draw);
		for (int i = from; i < to; i++) drawCell(paint, theme, i, i == over, dots, mouseX, mouseY);
		paint.done();
		draw.unclip();
		if (most() > 0) {
			float whole = most() + view();
			paint = Paint.on(draw);
			Shapes.scrollBar(paint, theme, right() + 4, top(), view(), shownScroll / whole, (shownScroll + view()) / whole);
			paint.done();
		}
	}

	private void drawCell(Paint paint, Theme theme, int i, boolean over, float dots, int mouseX, int mouseY) {
		Shot shot = shots.get(i);
		float x = x(i), y = y(i), high = row - GAP;
		if (ShotArt.picture(shot, cell, high, dots).broken()) paint.centered("Can't show this one", x + cell / 2, y + high / 2, Shapes.SMALL, false, theme.dim);
		boolean lit = over || i == chosen && minecraft.getLastInputType().isKeyboard();
		Motion motion = lights.get(shot);
		if (motion == null && lit) lights.put(shot, motion = new Motion());
		float light = motion == null ? 0 : motion.go(lit);
		if (motion != null && light == 0 && !lit) lights.remove(shot);
		boolean favorite = Shots.favorite(shot);
		if (favorite && light < 1) paint.icon("star", x + 5, y + 5, 9, Theme.alpha(theme.accent, Math.round(255 * (1 - light))), 0);
		if (light == 0) {
			paint.ring(x, y, cell, high, CORNER, Theme.alpha(theme.text, 26));
			return;
		}
		paint.round(x, y + high - CAPTION * 2.4F, cell, CAPTION * 2.4F, CORNER, 0, Theme.alpha(0, Math.round(200 * light)));
		paint.ring(x, y, cell, high, CORNER, paint.hair() * 2, Theme.alpha(theme.accent, Math.round(255 * light)), Theme.alpha(theme.accent, Math.round(255 * light)));
		ShotArt.Tool on = over ? toolAt(i, mouseX, mouseY) : null;
		paint.fade(light);
		for (ShotArt.Tool tool : ShotArt.TOOLS) {
			ShotArt.tool(paint, theme, tool, shot, toolX(i, tool), y + 4, SIDE, over ? tools[tool.ordinal()].go(tool == on) : 0, tool == ShotArt.Tool.DELETE && shot.equals(sure));
		}
		String text = shot.equals(said) && System.nanoTime() < sayingUntil ? saying : on != null ? on.label(shot, shot.equals(sure)) : shot.equals(sure) ? "Press Delete again" : dates.computeIfAbsent(shot, ShotArt::date);
		paint.text(paint.fit(text, Shapes.TEXT, false, cell - 12), x + 6, y + high - 8, Shapes.TEXT, false, 0xFFFFFFFF);
		paint.fade(1);
	}

	private void say(Shot shot, String text) {
		said = shot;
		saying = text;
		sayingUntil = System.nanoTime() + 1_500_000_000L;
	}

	private void use(ShotArt.Tool tool, Shot shot) {
		if (tool != ShotArt.Tool.DELETE) sure = null;
		switch (tool) {
			case COPY -> ShotCopy.copy(shot, text -> say(shot, text));
			case FAVORITE -> {
				if (!Shots.toggleFavorite(shot)) say(shot, "Could not save this");
			}
			case DELETE -> {
				if (!shot.equals(sure)) {
					sure = shot;
					return;
				}
				sure = null;
				if (!Shots.delete(shot)) say(shot, "Could not delete it");
			}
		}
		refresh();
	}

	private boolean onBar(double x, double y) {
		return most() > 0 && x >= right() + 1 && x < width - MARGIN && y >= top() && y < bottom();
	}

	private void toBar(double y) {
		scroll = Math.clamp((float) (y - top()) / view() * (most() + view()) - view() / 2, 0, most());
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (onBar(event.x(), event.y())) {
				dragging = true;
				toBar(event.y());
				return true;
			}
			int i = at(event.x(), event.y());
			if (i >= 0) {
				ShotArt.click();
				ShotArt.Tool tool = toolAt(i, event.x(), event.y());
				if (tool != null) use(tool, shots.get(i));
				else Game.setScreen(new ScreenshotViewScreen(this, shots.get(i)));
				return true;
			}
		}
		return super.clicked(event, doubleClick);
	}

	@Override
	protected boolean dragged(MouseButtonEvent event, double dx, double dy) {
		if (!dragging) return super.dragged(event, dx, dy);
		toBar(event.y());
		return true;
	}

	@Override
	protected boolean released(MouseButtonEvent event) {
		dragging = false;
		return super.released(event);
	}

	@Override
	protected boolean scrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.clamp(scroll - (float) scrollY * row / 2, 0, most());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (Modules.SCREENSHOTS.on() && PneumonoClient.SCREENSHOTS_KEY.matches(event)) {
			onClose();
			return true;
		}
		int step = event.key() == InputConstants.KEY_LEFT ? -1 : event.key() == InputConstants.KEY_RIGHT ? 1 : event.key() == InputConstants.KEY_UP ? -columns : event.key() == InputConstants.KEY_DOWN ? columns : 0;
		if (step != 0 && !shots.isEmpty()) {
			int next = chosen < 0 ? 0 : chosen + step;
			if (next >= 0 && next < shots.size()) chosen = next;
			// The buttons at the top must not react to Enter any more.
			setFocused(null);
			sure = null;
			reveal(chosen);
			return true;
		}
		if (chosen >= 0 && chosen < shots.size() && getFocused() == null) {
			Shot shot = shots.get(chosen);
			if (event.isConfirmation()) {
				Game.setScreen(new ScreenshotViewScreen(this, shot));
				return true;
			}
			ShotArt.Tool tool = tool(event);
			if (tool != null) {
				use(tool, shot);
				return true;
			}
		}
		return super.keyPressed(event);
	}

	/** The same keys here and in the large picture. */
	static ShotArt.Tool tool(KeyEvent event) {
		if (event.key() == InputConstants.KEY_DELETE) return ShotArt.Tool.DELETE;
		if (event.isCopy()) return ShotArt.Tool.COPY;
		return event.key() == InputConstants.KEY_F ? ShotArt.Tool.FAVORITE : null;
	}
}
