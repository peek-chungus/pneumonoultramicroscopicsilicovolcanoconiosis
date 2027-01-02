package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Look;
import dev.pneumono.client.Modules;
import dev.pneumono.client.OwnKeys;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.platform.TitleBase;
import dev.pneumono.client.skin.OwnSkin;
import dev.pneumono.core.Theme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The client's title screen, with the ways to play first. The buttons are the game's own, moved and drawn anew, so everything they
 * check (bans, demo mode, the multiplayer warning) still applies. Its sizes come from the height of the window, not from the
 * game's GUI scale: everything is a number of units, and the window is 360 of them high.
 */
public final class ClientTitleScreen extends TitleBase {
	/** A part of the name, in the color of the theme if it is bright. */
	private record Word(String text, boolean bright) {}

	private static final List<List<Word>> TALL = List.of(List.of(new Word("Magma", true)), List.of(new Word("Client", false)));
	/** For windows without room for that. */
	private static final List<List<Word>> LOW = List.of(List.of(new Word("Magma", true), new Word(" Client", false)));
	private static final String REALMS = "menu.online", LANGUAGE = "options.language", ACCESSIBILITY = "options.accessibility";
	/** Mojang's own word for the friends button of newer versions. */
	private static final String FRIENDS = "gui.friends.open";
	private static final List<String> PLAY = List.of("menu.singleplayer", "menu.multiplayer", "menu.playdemo");
	private static final List<String> SMALL = List.of(REALMS, FRIENDS, LANGUAGE, ACCESSIBILITY);
	private static final String SETTINGS = "Client settings", SCREENSHOTS = "Screenshots", SKIN = "Change skin";
	/** What the button with the music note is called. */
	private static final String MUSIC = "Menu music";
	private static final String QUIT = "menu.quit", OPTIONS = "menu.options";
	private static final int COLUMN = 98;
	private static final int UNITS_HIGH = 360;
	/** Smaller than this many dots of the monitor for a unit, and the small texts are hard to read. */
	private static final float SMALLEST = 1.7F;
	private static final float SIDE = 38, WIDTH = 198, TALL_LETTERS = 37, LOW_LETTERS = 24, LINE = 1, UNDER_NAME = 16, TALL_LOGO = 64, LOW_LOGO = 32, BESIDE_LOGO = 6, BIG = 33, ROW = 23, LITTLE = 19, GAP = 5, BREAK = 8, FOOTER = 20;
	private static final float FOOTER_TEXT = 6, SWATCH = 7;
	/** The player's character: how high it is, how far its feet are from the bottom and its middle from the right, and the room that it needs at each side. */
	private static final float CHARACTER = 168, FEET = 50, FROM_RIGHT = 72, AROUND = 50;

	private Button realms;
	/** Units of the game's GUI for each of ours. */
	private float unit;
	private int left;
	private float nameTop;
	private boolean tall;
	/** How big the logo beside the name is, or 0 if there is no room for it. */
	private float logo;
	/** Whether it is the one of lava. */
	private boolean lava;
	private float bottom;
	private float footer;
	private float swatchLeft;
	private int laidOut;
	private Look.Font laidOutFor;
	/** A little to the menu, in degrees. */
	private static final float TURN = 24;
	private final Motion[] picked = new Motion[Theme.values().length];
	private final long opened = System.nanoTime();
	private Button skin;
	/** The middle of the character, or 0 if there is no room for it. */
	private float character;
	private int mouseX, mouseY;

	{
		for (int i = 0; i < picked.length; i++) picked[i] = new Motion();
	}

	/** Swaps in this screen for the game's own title screen, and back when the feature is off. Leaves other screens alone. */
	public static Screen swap(Screen screen) {
		if (screen == null) return null;
		boolean on = Modules.LOOK.on();
		if (on && plain(screen)) return new ClientTitleScreen();
		if (!on && screen instanceof ClientTitleScreen) return new TitleScreen();
		return screen;
	}

	/** The game's own title screen, or one that a mod shows instead and that is no different, as Force Close Loading Screen does. */
	private static boolean plain(Screen screen) {
		Class<?> type = screen.getClass();
		return type == TitleScreen.class || type.getSuperclass() == TitleScreen.class && type.getDeclaredMethods().length == 0;
	}

	/**
	 * The game's own title screen gets a way to the settings too, or turning this one off could not be undone from there. So
	 * does the pause menu, for players who do not know the key.
	 */
	public static void addSettingsButton(Screen screen) {
		if (plain(screen)) Game.addWidget(screen, settingsButton(screen).bounds(4, 4, COLUMN, 20).build());
		else if (screen instanceof PauseScreen pause && pause.showsPauseMenu()) addBesideOptions(pause);
	}

	/** To the right of the game's options. The game's own buttons stay where they are, because players press them without looking. */
	private static void addBesideOptions(PauseScreen screen) {
		Button options = null;
		int x = 0;
		for (GuiEventListener child : screen.children()) if (child instanceof Button button && key(button).equals(OPTIONS)) options = button;
		// Behind the last one in that row, also if that belongs to another mod.
		if (options != null) for (GuiEventListener child : screen.children()) {
			if (child instanceof Button button && button.getY() < options.getBottom() && button.getBottom() > options.getY()) x = Math.max(x, button.getRight() + 8);
			// The Tab key would get to those below before the new one.
			if (child instanceof AbstractWidget widget && widget.getY() >= options.getBottom()) widget.setTabOrderGroup(1);
		}
		Button.Builder settings = settingsButton(screen);
		// The logo needs little room. Its name shows under the mouse.
		int side = options == null ? 20 : options.getHeight();
		if (options != null && x + side <= screen.width) settings.bounds(x, options.getY(), side, side);
		else settings.bounds(screen.width - side - 4, 4, side, side);
		KeyMapping key = PneumonoClient.MENU_KEY, other = OwnKeys.takenBy(key);
		if (other != null) settings.tooltip(Tooltip.create(Component.literal(SETTINGS + ". " + OwnKeys.taken(key, other) + ". To open these with a key, pick another one in the game's Controls")));
		else if (!key.isUnbound()) settings.tooltip(Tooltip.create(Component.literal(SETTINGS + ". ").append(key.getTranslatedKeyMessage()).append(" opens them while you play")));
		else settings.tooltip(Tooltip.create(Component.literal(SETTINGS)));
		Button button = settings.build();
		ButtonLook.set(button, new ButtonLook(ButtonLook.Kind.LOGO, null, null));
		Game.addWidget(screen, button);
		if (!Modules.SCREENSHOTS.on()) return;
		// Below that one, or above it where another mod has something.
		int below = button.getBottom() + 4, above = button.getY() - 4 - side;
		boolean taken = screen.children().stream().anyMatch(c -> c instanceof AbstractWidget w && w.getX() < button.getRight() && w.getRight() > button.getX() && w.getY() < below + side && w.getBottom() > below);
		Button screenshots = screenshotsButton(screen).bounds(button.getX(), (taken || below + side > screen.height) && above >= 0 ? above : below, side, side)
				.tooltip(Tooltip.create(Component.literal(SCREENSHOTS))).build();
		ButtonLook.set(screenshots, new ButtonLook(ButtonLook.Kind.LOGO, "screenshots", null));
		Game.addWidget(screen, screenshots);
	}

	private static Button.Builder screenshotsButton(Screen parent) {
		return Button.builder(Component.literal(SCREENSHOTS), b -> Game.setScreen(new ScreenshotScreen(parent)));
	}

	/** The music note. It has a line through it while the music is off. */
	private static Button musicButton() {
		Button button = Button.builder(Component.literal(MUSIC), b -> {
			Modules.MENU_SOUNDS.switchMusic();
			showMusic(b);
		}).size(20, 20).build();
		showMusic(button);
		return button;
	}

	private static void showMusic(Button button) {
		boolean on = Modules.MENU_SOUNDS.music.get();
		ButtonLook.set(button, new ButtonLook(ButtonLook.Kind.SMALL, on ? "menu_sounds" : "music_off", ""));
		button.setTooltip(Tooltip.create(Component.literal(on ? "Music is on. Click to turn it off" : "Music is off. Click to turn it on")));
	}

	private static Button.Builder settingsButton(Screen parent) {
		return Button.builder(Component.literal(SETTINGS), b -> Game.setScreen(new MenuScreen(parent)));
	}

	@Override
	protected void init() {
		super.init();
		// FancyMenu has the game's logo, splash text and version drawn by widgets, right over the name and version of this screen.
		for (GuiEventListener child : List.copyOf(children())) if (child.getClass().getName().startsWith("de.keksuccino.fancymenu.")) removeWidget(child);
		addRenderableWidget(settingsButton(this).build());
		// Square, so that it goes to the small ones at the bottom.
		if (Modules.SCREENSHOTS.on()) addRenderableWidget(screenshotsButton(this).size(20, 20).tooltip(Tooltip.create(Component.literal(SCREENSHOTS))).build());
		if (Modules.MENU_SOUNDS.on()) addRenderableWidget(musicButton());
		skin = Modules.SKINS.on() ? addRenderableWidget(Button.builder(Component.literal(SKIN), b -> Game.setScreen(new SkinScreen(this))).size(20, 20).build()) : null;
		layOut();
	}

	private static String key(Button button) {
		return button.getMessage().getContents() instanceof TranslatableContents t ? t.getKey() : "";
	}

	@Override
	protected Button realms() {
		return realms;
	}

	private void layOut() {
		laidOut = children().size();
		laidOutFor = Modules.LOOK.font.get();
		realms = null;
		List<Button> big = new ArrayList<>(), rows = new ArrayList<>(), little = new ArrayList<>();
		Button quit = null, music = null;
		PlainTextButton copyright = null;
		for (GuiEventListener child : children()) {
			// Essential draws a menu of its own, and these only stand in for its parts. They show their names when they are moved.
			if (!(child instanceof Button button) || child.getClass().getName().startsWith("gg.essential.") || !Game.visible(button)) continue;
			String key = key(button);
			if (button == skin) continue;
			if (button instanceof PlainTextButton line) copyright = line;
			else if (button.getMessage().getString().equals(MUSIC)) music = button;
			else if (PLAY.contains(key)) big.add(button);
			else if (key.equals(QUIT)) quit = button;
			else if (SMALL.contains(key) || ButtonLook.square(button)) little.add(button);
			else rows.add(button);
			if (key.equals(REALMS)) realms = button;
		}
		rows.sort(Comparator.comparingInt(ClientTitleScreen::rank));
		little.sort(Comparator.comparingInt(button -> SMALL.contains(key(button)) ? SMALL.indexOf(key(button)) : SMALL.size()));
		if (skin != null && !roomForCharacter()) little.add(skin);
		if (quit != null) little.add(quit);

		int scale = Math.max(1, minecraft.getWindow().getGuiScale());
		float buttons = UNDER_NAME + big.size() * (BIG + GAP) + (rows.size() + 1) / 2 * (ROW + GAP) + BREAK + (little.size() + 7) / 8 * (LITTLE + GAP);
		unit = Math.max(height / (float) UNITS_HIGH, SMALLEST / scale);
		float needed = TALL.size() * TALL_LETTERS * LINE + buttons;
		tall = height / (needed + 2 * FOOTER) >= unit;
		if (!tall) needed = LOW.size() * LOW_LETTERS * LINE + buttons;
		unit = Math.min(unit, Math.min(height / (needed + 2 * FOOTER), width / (WIDTH + 2 * 8)));
		left = Math.round(Math.min(SIDE * unit, Math.max(8 * unit, (width - WIDTH * unit) / 3)));
		int right = left + Math.round(WIDTH * unit), gap = Math.max(1, Math.round(GAP * unit)), order = -children().size();
		nameTop = Math.max(4, (height - (needed + FOOTER) * unit) / 2);
		float nameWidth = 0;
		for (List<Word> line : tall ? TALL : LOW) {
			float wide = 0;
			for (Word word : line) wide += Paint.width(word.text, (tall ? TALL_LETTERS : LOW_LETTERS) * unit, true, scale);
			nameWidth = Math.max(nameWidth, wide);
		}
		logo = (tall ? TALL_LOGO : LOW_LOGO) * unit;
		if (left + logo + (BESIDE_LOGO + 8) * unit + nameWidth > width) logo = 0;
		int y = Math.round(nameTop + (needed - buttons + UNDER_NAME) * unit);
		for (Button button : big) {
			place(button, left, y, right - left, Math.round(BIG * unit), order++);
			String icon = key(button).equals("menu.multiplayer") ? "multiplayer" : "singleplayer";
			ButtonLook.set(button, new ButtonLook(ButtonLook.Kind.BIG, icon, null));
			y = button.getBottom() + gap;
		}
		int high = Math.round(ROW * unit), both = right - left - gap;
		for (int i = 0; i < rows.size(); i += 2) {
			Button first = rows.get(i), second = i + 1 < rows.size() ? rows.get(i + 1) : null;
			ButtonLook.set(first, row(first));
			int wide = right - left;
			if (second != null) {
				ButtonLook.set(second, row(second));
				// Both get half of the row, unless one has a name that needs more.
				int least = (int) Math.ceil(ButtonLook.of(first).width(first, high, scale)), most = both - (int) Math.ceil(ButtonLook.of(second).width(second, high, scale));
				wide = least > most ? both / 2 : Math.clamp(both / 2, least, most);
				place(second, left + wide + gap, y, both - wide, high, order + 1);
			}
			place(first, left, y, wide, high, order);
			order += 2;
			y += high + gap;
		}
		y += Math.round(BREAK * unit);
		int x = left, low = Math.round(LITTLE * unit), between = Math.max(1, Math.round(4 * unit));
		for (Button button : little) {
			ButtonLook look = small(button);
			int wide = look == null ? button.getWidth() : (int) Math.ceil(look.width(button, low, scale));
			if (x > left && x + wide > right) {
				x = left;
				y += low + between;
			}
			// Leaving is far away from the rest.
			int at = button == quit ? right - wide : x;
			if (look == null) {
				button.setPosition(at, y + (low - button.getHeight()) / 2);
				button.setTabOrderGroup(order++);
			} else {
				place(button, at, y, wide, low, order++);
				ButtonLook.set(button, look);
			}
			x = at + wide + between;
		}
		bottom = y + low;
		if (music != null) {
			int edge = Math.round(12 * unit);
			place(music, width - low - edge, edge, low, low, order++);
		}
		character = 0;
		if (skin != null) skin.setTooltip(little.contains(skin) ? Tooltip.create(Component.literal(SKIN)) : null);
		if (skin != null && !little.contains(skin)) {
			character = width - FROM_RIGHT * unit;
			ButtonLook look = new ButtonLook(ButtonLook.Kind.SMALL, "skins", null);
			int wide = (int) Math.ceil(look.width(skin, low, scale));
			place(skin, Math.round(character - wide / 2F), Math.round(height - (FEET - 9) * unit), wide, low, order);
			ButtonLook.set(skin, look);
		}

		footer = height - 9 * unit;
		float text = FOOTER_TEXT * unit;
		swatchLeft = left + Paint.width(PneumonoClient.MINECRAFT, text, false, scale) + 10 * unit;
		if (copyright != null) {
			int wide = (int) Math.ceil(Paint.width(copyright.getMessage().getString(), text, false, scale)), tall = Math.round(10 * unit);
			copyright.setSize(wide, tall);
			copyright.setPosition(Math.max(0, width - wide - Math.round(Math.min(left, 12 * unit))), Math.round(footer) - tall / 2);
			ButtonLook.set(copyright, new ButtonLook(ButtonLook.Kind.LINE, null, null));
		}
	}

	/** Next to the menu, in units of a window that is not narrow. */
	private boolean roomForCharacter() {
		float unit = Math.max(height / (float) UNITS_HIGH, SMALLEST / Math.max(1, minecraft.getWindow().getGuiScale()));
		return width >= (SIDE + WIDTH + 2 * AROUND + FROM_RIGHT - AROUND + 10) * unit && height >= (CHARACTER + FEET + 10) * unit;
	}

	private boolean onCharacter(double x, double y) {
		float feet = height - FEET * unit;
		return character > 0 && Math.abs(x - character) < CHARACTER * 0.24F * unit && y < feet && y > feet - CHARACTER * unit;
	}

	/** Seconds for the character's breath, or none of it without animations. */
	static float breath(long since) {
		return Modules.LOOK.animated.get() && Modules.LOOK.moving.get() ? (System.nanoTime() - since) / 1e9F : 0;
	}

	private void drawCharacter(Draw draw) {
		float high = CHARACTER * unit, feet = height - FEET * unit, middle = feet - high / 2;
		Paint paint = Paint.on(draw);
		// Its shadow on the grass.
		paint.glow(character - high * 0.17F, feet - high * 0.012F, high * 0.34F, high * 0.02F, high * 0.01F, high * 0.05F, 0x90000000);
		paint.done();
		boolean away = minecraft.getLastInputType().isKeyboard();
		float aside = away ? 30 : (float) Math.toDegrees(Math.atan((character - mouseX) / (150 * unit))), down = away ? 0 : (float) Math.toDegrees(Math.atan((mouseY - feet + high * 0.9F) / (260 * unit)));
		draw.character(OwnSkin.now(), character, middle, high, TURN, Math.clamp(aside - TURN, -45, 45), 4, down * 0.35F, breath(opened));
	}

	/** Ours comes first, then the game's options, and then those of other mods. */
	private static int rank(Button button) {
		return key(button).equals(OPTIONS) ? 1 : button.getMessage().getString().equals(SETTINGS) ? 0 : 2;
	}

	private static ButtonLook row(Button button) {
		String icon = icon(key(button), button.getMessage().getString());
		return new ButtonLook(icon == null ? ButtonLook.Kind.PLAIN : ButtonLook.Kind.ROW, icon, null);
	}

	private static String icon(String key, String name) {
		return switch (key) {
			case OPTIONS -> "options";
			case "modmenu.title" -> "mods";
			default -> name.equals(SETTINGS) ? "title_screen" : null;
		};
	}

	/** Null for a button with a picture of another mod, which draws itself. */
	private static ButtonLook small(Button button) {
		return switch (key(button)) {
			case REALMS -> new ButtonLook(ButtonLook.Kind.SMALL, "realms", button.getMessage().getString().replace("Minecraft ", ""));
			case FRIENDS -> new ButtonLook(ButtonLook.Kind.SMALL, "friends", "");
			case LANGUAGE -> new ButtonLook(ButtonLook.Kind.SMALL, "language", "");
			case ACCESSIBILITY -> new ButtonLook(ButtonLook.Kind.SMALL, "accessibility", "");
			case QUIT -> new ButtonLook(ButtonLook.Kind.SMALL, "quit", button.getMessage().getString().replace("Quit Game", "Quit"));
			default -> button.getMessage().getString().equals(SKIN) ? new ButtonLook(ButtonLook.Kind.SMALL, "skins", "") : button.getMessage().getString().equals(SCREENSHOTS) ? new ButtonLook(ButtonLook.Kind.SMALL, "screenshots", "") : null;
		};
	}

	private static void place(Button button, int x, int y, int width, int height, int order) {
		button.setPosition(x, y);
		button.setSize(width, height);
		// The Tab key goes the same way as the eyes.
		button.setTabOrderGroup(order);
	}

	@Override
	protected void drawBackground(Draw draw) {
		// Other mods can add their buttons after init.
		if (children().size() != laidOut || laidOutFor != Modules.LOOK.font.get()) layOut();
		Scenery.SHARED.draw(draw, false);
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		// So that the name and the buttons stand out.
		paint.shade(0, 0, Math.min(width, (SIDE + WIDTH) * 1.9F * unit), height, true, Theme.alpha(theme.light() ? theme.panel : theme.skyTop, 165));
		float low = 34 * unit;
		paint.rect(0, height - low, width, low, Theme.alpha(theme.light() ? theme.panel : 0, 0), Theme.alpha(theme.light() ? theme.panel : 0, 170));
		paint.done();
		if (character > 0) drawCharacter(draw);
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		// For the next frame: the character looks at the mouse, and is drawn before this is known.
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		drawName(draw, paint, theme);

		float text = FOOTER_TEXT * unit;
		if (fits(swatchLeft - 6 * unit)) paint.text(PneumonoClient.MINECRAFT, left, footer, text, false, Theme.mix(theme.dim, theme.text, 0.6));
		if (swatchesFit()) {
			Theme hovered = swatchAt(mouseX, mouseY);
			for (Theme t : Theme.values()) {
				float light = picked[t.ordinal()].at(t == theme || t == hovered), side = (SWATCH + light) * unit;
				float x = swatchLeft + (t.ordinal() * (SWATCH + 5) + SWATCH / 2) * unit;
				paint.round(x - side / 2, footer - side / 2, side, side, side / 2, t.accent, t.lavaCool);
				float ring = side + 4 * unit;
				paint.ring(x - ring / 2, footer - ring / 2, ring, ring, ring / 2, Theme.alpha(theme.text, Math.round(light * (t == theme ? 230 : 120))));
			}
			if (hovered != null) {
				String name = NAMES[hovered.ordinal()];
				float w = paint.width(name, text, false) + 10 * unit, h = 13 * unit, y = footer - 24 * unit;
				paint.round(swatchLeft - 5 * unit, y, w, h, 4 * unit, Theme.alpha(theme.panel, 235));
				paint.text(name, swatchLeft, y + h / 2, text, false, theme.text);
			}
		}
		paint.done();
	}

	/** Whether the logo is there. For tests. */
	public boolean logoReady() {
		return logo == 0 || !lava || Logo.ready();
	}

	private void drawName(Draw draw, Paint paint, Theme theme) {
		float size = (tall ? TALL_LETTERS : LOW_LETTERS) * unit, middle = nameTop + size * LINE / 2, start = left;
		if (logo > 0) {
			float center = nameTop + (tall ? TALL : LOW).size() * size * LINE / 2;
			lava = tall && Logo.lava(draw, logo);
			if (lava) Logo.drawLava(draw, left, center, logo);
			else Logo.draw(paint, left, center - logo / 2, logo, theme.light());
			start += logo + BESIDE_LOGO * unit;
		}
		for (List<Word> line : tall ? TALL : LOW) {
			float x = start, shadow = start;
			// It has to be easy to read on any part of the sky.
			if (!theme.light()) for (Word word : line) shadow = paint.text(word.text, shadow, middle + size * 0.07F, size, true, 0x66000000);
			for (Word word : line) x = paint.text(word.text, x, middle, size, true, word.bright ? theme.accent : theme.text);
			middle += size * LINE;
		}
	}

	private static final String[] NAMES = names();

	private static String[] names() {
		String[] names = new String[Theme.values().length];
		for (Theme t : Theme.values()) names[t.ordinal()] = t.name().charAt(0) + t.name().substring(1).toLowerCase(Locale.ROOT) + " theme";
		return names;
	}

	/** On a narrow window the copyright line needs the space. The theme can still be picked in the client settings. */
	private boolean swatchesFit() {
		return fits(swatchLeft + (Theme.values().length * (SWATCH + 5) + 6) * unit) && bottom < footer - 8 * unit;
	}

	/** Whether the copyright line leaves this much of the bottom row free. */
	private boolean fits(float right) {
		for (GuiEventListener child : children()) {
			if (child instanceof PlainTextButton line && line.getX() < right) return false;
		}
		return true;
	}

	private Theme swatchAt(double x, double y) {
		if (!swatchesFit() || Math.abs(y - footer) > 8 * unit || x < swatchLeft - 2.5F * unit) return null;
		int i = (int) ((x - swatchLeft + 2.5F * unit) / ((SWATCH + 5) * unit));
		return i < Theme.values().length ? Theme.values()[i] : null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// "Quit Game" comes up right under the mouse after "Save and Quit to Title", so a double click there would end the game.
		if (System.nanoTime() - opened < MenuScreen.DOUBLE_CLICK) return true;
		Theme picked = event.button() == InputConstants.MOUSE_BUTTON_LEFT ? swatchAt(event.x(), event.y()) : null;
		if (picked == null) {
			if (super.mouseClicked(event, doubleClick)) return true;
			if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !onCharacter(event.x(), event.y())) return false;
			ShotArt.click();
			Game.setScreen(new SkinScreen(this));
			return true;
		}
		Modules.LOOK.theme.set(picked);
		PneumonoClient.save();
		return true;
	}
}
