package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.pneumono.client.Modules;
import dev.pneumono.client.OwnKeys;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.shots.Shot;
import dev.pneumono.client.shots.ShotCopy;
import dev.pneumono.client.shots.ShotPictures;
import dev.pneumono.client.shots.Shots;
import dev.pneumono.core.Theme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * The last screenshot, in the top right corner for a few seconds, below what the game shows there. While a menu is open, the mouse can go there: small buttons come up,
 * and a click on the picture opens it. Render thread only.
 */
public final class ScreenshotPopup {
	private static final float WIDTH = 132, PAD = 4, PICTURE = 70, LINE = 17, EDGE = 8, SIDE = 20, GAP = 6;
	private static final float HEIGHT = PAD + PICTURE + LINE;
	/** In seconds. */
	private static final float COMES = 0.28F, GOES = 0.22F, FLASH = 0.35F, LONGEST_FRAME = 0.1F;

	private static Shot shot;
	private static float age;
	private static long last;
	private static float top = EDGE;
	private static boolean away;
	private static boolean drawnWithout;
	/** What to say in place of "Screenshot saved", and until when. */
	private static String said = "";
	private static float saidUntil;
	private static boolean sure;
	private static final Motion[] LIGHTS = {new Motion(), new Motion(), new Motion()};
	private static final Motion OVER = new Motion(), READY = new Motion();

	private ScreenshotPopup() {}

	public static void show(Shot taken) {
		shot = taken;
		age = 0;
		last = System.nanoTime();
		away = false;
		said = "";
		keyName = ""; // Another feature with the same key may have been switched since the last one.
		sure = false;
		READY.restart();
		OVER.restart();
	}

	/** Which screenshot is there, or null. */
	public static Shot shown() {
		return shot;
	}

	/** It would cover a part of the menu with all of them. */
	static void close() {
		shot = null;
	}

	/** The next screenshot must not show this one. */
	public static void makeWay() {
		if (shot == null) return;
		drawnWithout = false;
		away = true;
		close();
	}

	/** Whether the last frame was drawn without it. */
	public static boolean outOfTheWay() {
		if (away && drawnWithout) away = false;
		return !away;
	}

	/** Whether there is nothing to draw. Asked in every frame. */
	public static boolean gone() {
		if (away) drawnWithout = true;
		return shot == null;
	}

	private static float scale() {
		return Game.uiScale();
	}

	/** Where its upper edge is, in its own units. */
	public static float top() {
		return top;
	}

	/** How much of the corner the icons of the player's effects take: one row for good ones, and one below for bad ones. */
	private static int effects() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.player.getActiveEffects().isEmpty()) return 0;
		Screen screen = Game.screen();
		if (screen != null && screen.showsActiveEffects()) return 0;
		int high = 0;
		for (MobEffectInstance effect : minecraft.player.getActiveEffects()) if (effect.showIcon()) high = Math.max(high, effect.getEffect().value().isBeneficial() ? 25 : 51);
		return high;
	}

	/** @param notices how much of the corner the game's own notices take, in its units */
	public static void draw(Draw whole, int notices) {
		long now = System.nanoTime();
		float step = Math.min(LONGEST_FRAME, (now - last) / 1e9F), stays = COMES + Modules.SCREENSHOTS.seconds.get().floatValue();
		last = now;
		ShotPictures.frame();
		Draw draw = whole.scaled(scale());
		float x = draw.screenWidth() - WIDTH - EDGE, free = Math.max(notices, effects()) / scale() + EDGE;
		free = Math.max(EDGE, Math.min(free, draw.screenHeight() - HEIGHT - EDGE));
		// It makes way when something comes up there, but not by a jump.
		top = age == 0 || !Modules.LOOK.animated.get() || Math.abs(free - top) < 0.1F ? free : top + (free - top) * Math.min(1, step * 14);
		float y = top;
		boolean mouse = Game.screen() != null;
		double mouseX = mouse ? mouseX() : -1, mouseY = mouse ? mouseY() : -1;
		boolean over = mouse && over(mouseX, mouseY, x, y);
		// It stays as long as the mouse is on it.
		age = over && age > COMES ? Math.min(age, stays - 1) : age + step;
		if (!over) sure = false;
		boolean moves = Modules.LOOK.animated.get();
		float in = moves ? Math.min(1, age / COMES) : 1, out = Math.max(0, (age - stays) / GOES);
		if (out >= 1 || !moves && out > 0) {
			close();
			draw.pop();
			return;
		}
		float shown = (1 - (1 - in) * (1 - in) * (1 - in)) * (1 - out * out);
		x += (1 - shown) * (WIDTH + EDGE) * 0.6F;
		Theme theme = Theme.current();
		ShotPictures.Picture picture = ShotArt.picture(shot, WIDTH - 2 * PAD, PICTURE, draw.dots());
		Paint paint = Paint.on(draw).fade(shown);
		paint.glow(x, y + 3, WIDTH, HEIGHT, 8, 12, Theme.alpha(0, 110));
		paint.round(x, y, WIDTH, HEIGHT, 8, Theme.alpha(theme.panel, 242));
		paint.ring(x, y, WIDTH, HEIGHT, 8, Theme.alpha(theme.text, 40));
		paint.round(x + PAD, y + PAD, WIDTH - 2 * PAD, PICTURE, 5, Theme.alpha(theme.hover, 255));
		paint.done();
		ShotArt.draw(draw, picture, x + PAD, y + PAD, WIDTH - 2 * PAD, PICTURE, 5, shown * READY.go(picture.ready()));

		paint = Paint.on(draw).fade(shown);
		float light = OVER.go(over);
		if (light > 0) paint.round(x + PAD, y + PAD, WIDTH - 2 * PAD, PICTURE, 5, Theme.alpha(0, Math.round(120 * light)));
		float flash = moves ? Math.max(0, 1 - age / FLASH) : 0;
		if (flash > 0) paint.round(x + PAD, y + PAD, WIDTH - 2 * PAD, PICTURE, 5, Theme.alpha(0xFFFFFF, Math.round(200 * flash * flash)));
		paint.ring(x + PAD, y + PAD, WIDTH - 2 * PAD, PICTURE, 5, Theme.alpha(theme.text, 36));
		String text = age < saidUntil ? said : "Screenshot saved";
		ShotArt.Tool on = over ? toolAt(mouseX, mouseY, x, y) : null;
		if (light > 0) {
			paint.fade(shown * light);
			for (ShotArt.Tool tool : ShotArt.TOOLS) {
				ShotArt.tool(paint, theme, tool, shot, toolX(tool, x), toolY(y), SIDE, LIGHTS[tool.ordinal()].go(tool == on), sure && tool == ShotArt.Tool.DELETE);
			}
			paint.fade(shown);
			if (on != null && age >= saidUntil) text = on.label(shot, sure);
			else if (over && age >= saidUntil) text = "Click to open";
		}
		float middle = y + PAD + PICTURE + LINE / 2;
		paint.round(x + PAD + 1, middle - 4.5F, 9, 9, 4.5F, theme.accent);
		paint.icon("check", x + PAD + 2.5F, middle - 3, 6, theme.onAccent, theme.onAccent);
		String key = mouse ? "" : key();
		float room = WIDTH - 2 * PAD - 15 - (key.isEmpty() ? 0 : paint.width(key, Shapes.SMALL, false) + 6);
		paint.text(paint.fit(text, Shapes.TEXT, false, room), x + PAD + 14, middle, Shapes.TEXT, false, theme.text);
		if (!key.isEmpty()) paint.text(key, x + WIDTH - PAD - 1 - paint.width(key, Shapes.SMALL, false), middle, Shapes.SMALL, false, theme.dim);
		paint.done();
		draw.pop();
	}

	private static KeyMapping named;
	private static String keyName = "", keyText = "";

	/** How to get to all of them, if there is a key for it. */
	private static String key() {
		KeyMapping key = PneumonoClient.SCREENSHOTS_KEY;
		if (key.isUnbound()) return "";
		String name = key.saveString();
		if (!name.equals(keyName)) {
			keyName = name;
			keyText = OwnKeys.takenBy(key) != null ? "" : key.getTranslatedKeyMessage().getString() + " to view";
		}
		return keyText;
	}

	private static double mouseX() {
		Window window = Minecraft.getInstance().getWindow();
		return Minecraft.getInstance().mouseHandler.getScaledXPos(window) / scale();
	}

	private static double mouseY() {
		Window window = Minecraft.getInstance().getWindow();
		return Minecraft.getInstance().mouseHandler.getScaledYPos(window) / scale();
	}

	private static boolean over(double mouseX, double mouseY, float x, float y) {
		return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + HEIGHT;
	}

	private static float toolX(ShotArt.Tool tool, float x) {
		int count = ShotArt.TOOLS.length;
		return x + (WIDTH - count * SIDE - (count - 1) * GAP) / 2 + tool.ordinal() * (SIDE + GAP);
	}

	private static float toolY(float y) {
		return y + PAD + (PICTURE - SIDE) / 2;
	}

	private static ShotArt.Tool toolAt(double mouseX, double mouseY, float x, float y) {
		for (ShotArt.Tool tool : ShotArt.TOOLS) {
			float left = toolX(tool, x), top = toolY(y);
			if (mouseX >= left && mouseX < left + SIDE && mouseY >= top && mouseY < top + SIDE) return tool;
		}
		return null;
	}

	private static void say(Shot about, String text) {
		if (!about.equals(shot)) return;
		said = text;
		saidUntil = age + 1.5F;
	}

	/** A click while a menu is open. Returns whether it was meant for the popup, and then the menu must not get it. */
	public static boolean clicked(MouseButtonEvent event) {
		if (shot == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		Window window = Minecraft.getInstance().getWindow();
		float x = (int) (window.getGuiScaledWidth() / scale()) - WIDTH - EDGE, y = top;
		double mouseX = event.x() / scale(), mouseY = event.y() / scale();
		if (!over(mouseX, mouseY, x, y)) return false;
		ShotArt.click();
		Shot clicked = shot;
		ShotArt.Tool tool = toolAt(mouseX, mouseY, x, y);
		if (tool != ShotArt.Tool.DELETE) sure = false;
		switch (tool) {
			case null -> {
				close();
				open(clicked);
			}
			case COPY -> ShotCopy.copy(clicked, text -> say(clicked, text));
			case FAVORITE -> say(clicked, !Shots.toggleFavorite(clicked) ? "Could not save this" : Shots.favorite(clicked) ? "Added to favorites" : "Taken out of favorites");
			case DELETE -> {
				saidUntil = 0;
				if (!sure) sure = true;
				else if (Shots.delete(clicked)) close();
				else say(clicked, "Could not delete it");
			}
		}
		return true;
	}

	private static void open(Shot clicked) {
		Screen under = Game.screen();
		if (under instanceof ScreenshotViewScreen view) under = view.list();
		Minecraft minecraft = Minecraft.getInstance();
		// The server has to hear that a chest is closed, in the way the game does it. There is no way back to it.
		if (under instanceof AbstractContainerScreen<?> && minecraft.player != null) {
			minecraft.player.closeContainer();
			under = null;
		}
		if (under != null && minecraft.player != null && !under.isPauseScreen() && !(under instanceof ScreenshotScreen)) under = null;
		ScreenshotScreen list = under instanceof ScreenshotScreen already ? already : new ScreenshotScreen(under);
		Game.setScreen(new ScreenshotViewScreen(list, clicked));
	}
}
