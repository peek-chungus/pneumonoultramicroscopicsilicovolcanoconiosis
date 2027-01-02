package dev.pneumono.client.hud;

import dev.pneumono.client.Clicks;
import dev.pneumono.client.gui.Motion;
import dev.pneumono.client.gui.Paint;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.ClickCounter;
import dev.pneumono.core.HudPosition.Anchor;
import dev.pneumono.core.KeyLabel;
import dev.pneumono.core.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

import java.util.List;

/** The movement keys, and below them the mouse buttons and the space bar for those who want them. */
public final class KeystrokesHud extends HudItem {
	private static final int KEY = 20, GAP = 1, WIDTH = KEY * 3 + GAP * 2;
	/** A mouse button. Two of them and the gap are one unit more than the keys, so the second one is that much smaller. */
	private static final int HALF = (WIDTH - GAP + 1) / 2;
	/** Lower than a key if there is only a name on it. */
	private static final int BUTTON = 16, SPACE = 9;
	private static final int BOX = 0x90000000, LETTER = 0xFFE4E4E4, PRESSED = 0xC8FFFFFF, PRESSED_LETTER = 0xFF101010;
	private static final long REFRESH = 100_000_000L;
	private static final String[] CLICKS = new String[100];

	public final Setting.Bool mouse = add(new Setting.Bool("mouse", "Left and right click", true));
	public final Setting.Bool clicks = add(new Setting.Bool("clicks", "CPS under the clicks", true));
	public final Setting.Bool space = add(new Setting.Bool("space", "Space bar", true));

	private final Motion[] lights = new Motion[7];
	/** How lit each of them is in this frame. */
	private final float[] lit = new float[lights.length];
	private String up = "", left = "", down = "", right = "", attack = "", use = "";
	private long next;

	public KeystrokesHud() {
		super("keystrokes", "Keystrokes", "Shows the movement keys and mouse buttons you press", false, Anchor.END, Anchor.START, -4, 38, false);
		for (int i = 0; i < lights.length; i++) lights[i] = new Motion();
	}

	/** Asking the system for the name of a key takes a while, so this only happens ten times a second. */
	@Override
	public void prepare(boolean editing) {
		long now = System.nanoTime();
		if (!editing && next != 0 && now - next < 0) return;
		next = now + REFRESH;
		Options o = Minecraft.getInstance().options;
		up = label(o.keyUp);
		left = label(o.keyLeft);
		down = label(o.keyDown);
		right = label(o.keyRight);
		attack = button(o.keyAttack);
		use = button(o.keyUse);
	}

	private int buttonHeight() {
		return clicks.get() ? KEY : BUTTON;
	}

	@Override public int width() {
		return WIDTH;
	}

	@Override public int height() {
		return KEY * 2 + GAP + (mouse.get() ? GAP + buttonHeight() : 0) + (space.get() ? GAP + SPACE : 0);
	}

	@Override
	public void paint(Paint paint, float x, float y, float scale, boolean background) {
		super.paint(paint, x, y, scale, background);
		Options o = Minecraft.getInstance().options;
		int step = KEY + GAP, below = step * 2;
		box(paint, 0, o.keyUp, x + step * scale, y, KEY, KEY, scale);
		box(paint, 1, o.keyLeft, x, y + step * scale, KEY, KEY, scale);
		box(paint, 2, o.keyDown, x + step * scale, y + step * scale, KEY, KEY, scale);
		box(paint, 3, o.keyRight, x + step * 2 * scale, y + step * scale, KEY, KEY, scale);
		if (mouse.get()) {
			box(paint, 4, o.keyAttack, x, y + below * scale, HALF, buttonHeight(), scale);
			box(paint, 5, o.keyUse, x + (HALF + GAP) * scale, y + below * scale, WIDTH - HALF - GAP, buttonHeight(), scale);
			below += buttonHeight() + GAP;
		}
		if (space.get()) box(paint, 6, o.keyJump, x, y + below * scale, WIDTH, SPACE, scale);
	}

	private void box(Paint paint, int i, KeyMapping key, float x, float y, int width, int height, float scale) {
		lit[i] = lights[i].go(key.isDown());
		round(paint, x, y, width * scale, height * scale, scale, Paint.mix(BOX, PRESSED, lit[i]));
	}

	@Override
	public void draw(Draw draw) {
		int step = KEY + GAP, y = step * 2;
		key(draw, 0, up, step, 0);
		key(draw, 1, left, 0, step);
		key(draw, 2, down, step, step);
		key(draw, 3, right, step * 2, step);
		if (mouse.get()) {
			button(draw, 4, attack, Clicks.LEFT, 0, y, HALF);
			button(draw, 5, use, Clicks.RIGHT, HALF + GAP, y, WIDTH - HALF - GAP);
			y += buttonHeight() + GAP;
		}
		if (space.get()) draw.fill(WIDTH / 2 - 10, y + SPACE / 2, WIDTH / 2 + 10, y + SPACE / 2 + 1, letter(6));
	}

	private void key(Draw draw, int i, String label, int x, int y) {
		text(draw, i, label, x, y + (KEY - 7) / 2F, KEY, 1);
	}

	private void button(Draw draw, int i, String label, ClickCounter counter, int x, int y, int width) {
		int height = buttonHeight();
		if (!clicks.get()) {
			text(draw, i, label, x, y + (height - 7) / 2F, width, 1);
			return;
		}
		text(draw, i, label, x, y + 3, width, 1);
		// About half as big, but in whole dots of the monitor, so that every line of a letter is as thick as the others.
		float dots = draw.dots(), small = Math.max(1, Math.round(dots * 0.6F)) / dots;
		text(draw, i, clicks(counter.perSecond(System.nanoTime())), x, y + 12.5F, width, small);
	}

	/** The color for what is written on it. */
	private int letter(int i) {
		return Paint.mix(LETTER, PRESSED_LETTER, lit[i]);
	}

	/** In the middle of its box, and smaller if it would not fit. */
	private void text(Draw draw, int i, String text, int x, float y, int width, float scale) {
		// The last unit of a text is empty.
		int wide = Math.max(1, draw.textWidth(text) - 1);
		float fit = Math.min(scale, (width - 2) / (float) wide);
		draw.push(x + (width - wide * fit) / 2, y + 3.5F * (scale - fit), fit);
		draw.plainText(text, 0, 0, letter(i));
		draw.pop();
	}

	/** The same few texts again and again. */
	private static String clicks(int perSecond) {
		int i = Math.clamp(perSecond, 0, CLICKS.length - 1);
		if (CLICKS[i] == null) CLICKS[i] = i + " CPS";
		return CLICKS[i];
	}

	private static String label(KeyMapping key) {
		return KeyLabel.of(key.saveString(), key.getTranslatedKeyMessage().getString());
	}

	/** Attack and use can be swapped, or on a key. */
	private static String button(KeyMapping key) {
		return switch (key.saveString()) {
			case "key.mouse.left" -> "LMB";
			case "key.mouse.right" -> "RMB";
			default -> label(key);
		};
	}

	/** Without the clicks there is nowhere to count them. */
	@Override
	public List<Setting<?>> shownSettings() {
		return mouse.get() ? settings() : settings().stream().filter(s -> s != clicks).toList();
	}
}
