package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Theme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * What nearly everyone changes on a new install, on one page: Minecraft's own settings and the features of the client, with a
 * line between them. In a narrow window the two are below each other. What most players want is on top, and what is alike is
 * together.
 */
final class FavoritesPage {
	static final int ROW = 14;
	/** From here on, two columns have room for a name and a slider each. */
	private static final int TWO_COLUMNS = 340;
	private static final int BETWEEN = 17;
	private static final int CONTROL = 88;
	private static final int VALUE = 38;
	private static final int SWITCH = Shapes.SWITCH_WIDTH;
	private static final int DOTS = 12;
	private static final int UNLIMITED = Options.UNLIMITED_FRAMERATE_CUTOFF;

	/** One line with a name on the left and something to change it on the right. */
	private abstract static class Row {
		final String name;
		private int line;
		private int left;
		int right;
		private KeyStop stop;
		/** One of the pictures in icons.txt, or null. */
		private String icon;
		private final Motion light = new Motion();

		Row(String name) {
			this.name = name;
		}

		abstract String help();

		/** What it is set to, for the narrator. */
		abstract String value();

		/** @param light how far it is lit, from 0 to 1 */
		abstract void draw(Paint paint, Theme theme, float middle, float light, int mouseX);

		abstract void click(double x);

		/** False if this key does nothing here. */
		abstract boolean key(KeyEvent event);
	}

	/** Rows below each other, and what they belong to. */
	private static final class Column {
		final String title;
		final List<Row> rows;
		private int line;

		Column(String title, Row... rows) {
			this.title = title;
			this.rows = List.of(rows);
		}
	}

	private final MenuScreen menu;
	private final Options options = Minecraft.getInstance().options;
	private final List<Column> columns;
	private final List<Row> rows;
	private final List<KeyStop> stops;
	private int left;
	private int right;
	private int top;
	private int visible;
	private int first;
	private int lines;
	private Slider dragging;
	/** Whether the next key becomes the one for the zoom. */
	private boolean waiting;
	/** Whether something of Minecraft's was changed, which it only saves when it is told to. */
	private boolean changed;

	FavoritesPage(MenuScreen menu) {
		this.menu = menu;
		columns = List.of(
				new Column("Minecraft",
						new Slider("Max FPS", "The most frames per second. No limit is the fastest", options.framerateLimit(), 10, UNLIMITED, 10, fps -> fps >= UNLIMITED ? "No limit" : Math.round(fps) + ""),
						new Slider("FOV", "How wide you see", options.fov(), 30, 110, 1, fov -> Math.round(fov) + ""),
						new Percent("FOV effects", "How much sprinting, speed and bows change the FOV", options.fovEffectScale(), 1),
						new Percent("Damage tilt", "How much the camera shakes when you get hurt", options.damageTiltStrength(), 1),
						new Percent("Sensitivity", "How fast the mouse turns the camera", options.sensitivity(), 2),
						new Percent("Music", "How loud the music is", options.getSoundSourceOptionInstance(SoundSource.MUSIC), 1),
						new Toggle("VSync", "Shows only whole frames, but limits FPS to your monitor and adds input delay", options.enableVsync()),
						new Toggle("View bobbing", "Moves the camera up and down while you walk", options.bobView()),
						new Mod(Modules.SPRINT_TOGGLE),
						new Choice("GUI scale", "How big Minecraft's menus, hotbar and chat are. The client's own menus keep their size", options.guiScale()::get, scale -> scale == 0 ? "Auto" : scale + "", this::stepGuiScale),
						new Choice("Particles", "How many particles Minecraft shows: all, decreased or minimal", () -> options.particles().get().ordinal(), amount -> options.particles().get().caption().getString(), by -> step(options.particles(), by)),
						new Link("Key binds", "Opens Minecraft's own key binds", () -> new KeyBindsScreen(menu, options)),
						new Link("Resource packs", "Opens Minecraft's own list of resource packs", this::packs)),
				new Column("Client mods", Stream.of(
						new Mod(hud("fps")), new Mod(hud("ping")), new Mod(Modules.NO_FOG), new Mod(Modules.FULLBRIGHT), new ZoomKey(),
						new Mod(hud("coordinates")), new Mod(Modules.ARMOR), new Mod(PackMods.EFFECTS), new Mod(Modules.SATURATION), new Mod(hud("keystrokes")), new Mod(hud("cps")), new Mod(Modules.CROSSHAIR),
						new Mod(Modules.CLEAR_VIEW), new Mod(Modules.BLOCK_OUTLINE)).filter(row -> !(row instanceof Mod mod) || mod.module.hasTile()).toArray(Row[]::new)));
		rows = columns.stream().flatMap(column -> column.rows.stream()).toList();
		for (Row row : rows) row.stop = new KeyStop(0, 0, 0, ROW, () -> row.name + ": " + row.value(), row::key);
		// The features of the client have the same pictures here as on their tiles.
		for (Row row : columns.get(1).rows) row.icon = row instanceof Mod mod ? mod.module.id : Modules.ZOOM.id;
		stops = rows.stream().map(row -> row.stop).toList();
	}

	private static Module hud(String id) {
		return Modules.HUD.stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow();
	}

	/** Gives every row its line. Call {@link #place} next. */
	void layOut(int left, int right) {
		this.left = left;
		this.right = right;
		boolean two = right - left >= TWO_COLUMNS;
		int width = two ? (right - left - BETWEEN) / 2 : right - left, line = 0;
		lines = 0;
		for (int i = 0; i < columns.size(); i++) {
			if (two) line = 0;
			int x = two ? left + i * (width + BETWEEN) : left;
			Column column = columns.get(i);
			column.line = line++;
			for (Row row : column.rows) {
				row.line = line++;
				row.left = x;
				row.right = x + width;
			}
			lines = Math.max(lines, line);
		}
	}

	int lines() {
		return lines;
	}

	/** Puts this many lines on the screen, starting with this one. */
	void place(int top, int visible, int first) {
		this.top = top;
		this.visible = visible;
		this.first = first;
		for (Row row : rows) {
			row.stop.setX(row.left);
			row.stop.setY(y(row.line));
			row.stop.setWidth(row.right - row.left);
		}
	}

	/** For the keyboard, one for each row, also for those that are not scrolled into view. */
	List<KeyStop> stops() {
		return stops;
	}

	/** The first line to show so that this can be seen. */
	int firstFor(GuiEventListener focused) {
		for (Column column : columns) {
			for (Row row : column.rows) {
				if (row.stop != focused) continue;
				// Going up to the first row of a column brings its title as well.
				int from = row == column.rows.getFirst() ? column.line : row.line;
				return Math.clamp(first, row.line - visible + 1, from);
			}
		}
		return first;
	}

	private int y(int line) {
		return top + (line - first) * ROW;
	}

	private boolean shows(int line) {
		return line >= first && line < first + visible;
	}

	/**
	 * Returns what the row under the mouse or chosen with the keyboard does, or null.
	 *
	 * @param sink how far below its place everything still is while the page comes up
	 */
	String draw(Paint paint, Theme theme, float sink, int mouseX, int mouseY) {
		Row chosen = null;
		for (Row row : rows) if (row.stop.chosen()) chosen = row;
		Row lit = chosen != null ? chosen : at(mouseX, mouseY);
		for (Column column : columns) {
			if (shows(column.line)) paint.text(column.title, column.rows.getFirst().left + 1, y(column.line) + 6 + sink, Shapes.SMALL, true, theme.accent);
		}
		for (Row row : rows) {
			if (!shows(row.line)) continue;
			float y = y(row.line) + sink, middle = y + ROW / 2F, light = row.light.go(row == lit), name = row.left + 5;
			Shapes.lit(paint, theme, row.left, y, row.right - row.left, ROW, light);
			if (row.icon != null) {
				paint.icon(row.icon, name, middle - 4.5F, 9, theme.accent, theme.text);
				name += 14;
			}
			paint.text(row.name, name, middle, Shapes.TEXT, false, theme.text);
			row.draw(paint, theme, middle, light, mouseX);
		}
		Column second = columns.get(1);
		int middle = second.rows.getFirst().left, line = Theme.alpha(theme.text, 26);
		if (middle > left) paint.rect(middle - BETWEEN / 2F, top + 2, paint.hair(), visible * ROW - 4, line);
		else if (shows(second.line)) paint.rect(left, y(second.line), right - left, paint.hair(), line);
		return waiting ? "Press the key to zoom with. Escape for no key" : lit == null ? null : lit.help();
	}

	private Row at(double x, double y) {
		int line = first + (int) Math.floor((y - top) / ROW);
		if (!shows(line)) return null;
		for (Row row : rows) if (row.line == line && x >= row.left && x < row.right) return row;
		return null;
	}

	boolean clicked(MouseButtonEvent event) {
		Row row = at(event.x(), event.y());
		if (row == null) return false;
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && settings(row) != null) menu.openSettings(settings(row));
		else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) row.click(event.x());
		return true;
	}

	private static Module settings(Row row) {
		return row instanceof Mod mod ? mod.dots ? mod.module : null : row instanceof ZoomKey ? Modules.ZOOM : null;
	}

	boolean dragged(double x) {
		if (dragging == null) return false;
		dragging.slide(x);
		return true;
	}

	void released() {
		dragging = null;
	}

	/** Whether the next key or mouse button belongs to {@link #bind}. */
	boolean waiting() {
		return waiting;
	}

	/** Takes this key for the zoom. Returns what is wrong with it, or nothing. */
	String bind(InputConstants.Key key) {
		if (!key.equals(InputConstants.UNKNOWN) && key.equals(Game.boundKey(PneumonoClient.MENU_KEY))) return "That key opens this menu. Pick another one";
		waiting = false;
		PneumonoClient.ZOOM_KEY.setKey(key);
		KeyMapping.resetMapping();
		if (!key.equals(InputConstants.UNKNOWN)) Modules.ZOOM.enabled.set(true);
		changed = true;
		return "";
	}

	/** The menu closes or shows something else. */
	void leave() {
		waiting = false;
		dragging = null;
		if (!changed) return;
		changed = false;
		options.save();
	}

	private <T> void set(OptionInstance<T> option, T value) {
		option.set(value);
		changed = true;
	}

	private <E extends Enum<E>> void step(OptionInstance<E> option, int by) {
		E[] all = option.get().getDeclaringClass().getEnumConstants();
		set(option, all[Math.floorMod(option.get().ordinal() + by, all.length)]);
	}

	/** Has the game lay out this screen again, which must be the last thing that happens. */
	private void stepGuiScale(int by) {
		int most = options.guiScale().values() instanceof OptionInstance.ClampingLazyMaxIntRange range ? range.maxInclusive() : 4;
		set(options.guiScale(), Math.floorMod(options.guiScale().get() + by, most + 1));
	}

	private Screen packs() {
		Minecraft minecraft = Minecraft.getInstance();
		return new PackSelectionScreen(minecraft.getResourcePackRepository(), packs -> {
			options.updateResourcePacks(packs);
			Game.setScreen(menu);
		}, minecraft.getResourcePackDirectory(), Component.translatable("resourcePack.title"));
	}

	private final class Toggle extends Row {
		private final String help;
		private final OptionInstance<Boolean> option;
		private final Motion on = new Motion();

		Toggle(String name, String help, OptionInstance<Boolean> option) {
			super(name);
			this.help = help;
			this.option = option;
		}

		@Override String help() {
			return help;
		}

		@Override String value() {
			return option.get() ? "On" : "Off";
		}

		@Override void draw(Paint paint, Theme theme, float middle, float light, int mouseX) {
			Shapes.toggle(paint, theme, right - 4 - SWITCH, middle - Shapes.SWITCH_HEIGHT / 2F, on.at(option.get()));
		}

		@Override void click(double x) {
			set(option, !option.get());
		}

		@Override boolean key(KeyEvent event) {
			if (!event.isSelection() && !(option.get() ? event.isLeft() : event.isRight())) return false;
			click(0);
			return true;
		}
	}

	private static final class Choice extends Row {
		private final String help;
		private final IntSupplier get;
		private final IntFunction<String> show;
		private final IntConsumer step;
		/** The text for this value, so that it is not built again for each frame. */
		private int shown;
		private String text;

		Choice(String name, String help, IntSupplier get, IntFunction<String> show, IntConsumer step) {
			super(name);
			this.help = help;
			this.get = get;
			this.show = show;
			this.step = step;
		}

		@Override String help() {
			return help;
		}

		@Override String value() {
			int now = get.getAsInt();
			if (text == null || now != shown) {
				shown = now;
				text = show.apply(now);
			}
			return text;
		}

		@Override void draw(Paint paint, Theme theme, float middle, float light, int mouseX) {
			Shapes.choice(paint, theme, value(), right - CONTROL, right - 4, middle, light, mouseX);
		}

		@Override void click(double x) {
			step.accept(x >= right - CONTROL - 4 && x < right - CONTROL / 2.0 ? -1 : 1);
		}

		@Override boolean key(KeyEvent event) {
			if (!event.isLeft() && !event.isRight() && !event.isSelection()) return false;
			step.accept(event.isLeft() ? -1 : 1);
			return true;
		}
	}

	/** A number that Minecraft keeps as a whole one. */
	private class Slider extends Row {
		private final String help;
		private final Supplier<Double> get;
		private final Consumer<Double> set;
		private final double min;
		private final double max;
		private final double step;
		private final DoubleFunction<String> show;
		/** The text for this value, so that it is not built again for each frame. */
		private double shown;
		private String text;

		Slider(String name, String help, OptionInstance<Integer> option, double min, double max, double step, DoubleFunction<String> show) {
			this(name, help, () -> (double) option.get(), value -> FavoritesPage.this.set(option, (int) Math.round(value)), min, max, step, show);
		}

		Slider(String name, String help, Supplier<Double> get, Consumer<Double> set, double min, double max, double step, DoubleFunction<String> show) {
			super(name);
			this.help = help;
			this.get = get;
			this.set = set;
			this.min = min;
			this.max = max;
			this.step = step;
			this.show = show;
		}

		@Override String help() {
			return help;
		}

		@Override String value() {
			double now = get.get();
			if (text == null || now != shown) {
				shown = now;
				text = show.apply(now);
			}
			return text;
		}

		private int from() {
			return right - CONTROL;
		}

		private int to() {
			return right - 4 - VALUE;
		}

		@Override void draw(Paint paint, Theme theme, float middle, float light, int mouseX) {
			String value = value();
			paint.text(value, right - 4 - paint.width(value, Shapes.TEXT, false), middle, Shapes.TEXT, false, theme.accent);
			Shapes.slider(paint, theme, from(), to(), middle, (float) Math.clamp((get.get() - min) / (max - min), 0.0, 1.0), dragging == this ? 1 : light, true);
		}

		@Override void click(double x) {
			if (x < from() - 4) return;
			dragging = this;
			slide(x);
		}

		private void slide(double x) {
			change(min + Math.clamp((x - from()) / (to() - from()), 0.0, 1.0) * (max - min));
		}

		private void change(double value) {
			double next = Math.clamp(min + Math.round((value - min) / step) * step, min, max);
			if (next != get.get()) set.accept(next);
		}

		@Override boolean key(KeyEvent event) {
			if (!event.isLeft() && !event.isRight()) return false;
			change(get.get() + (event.isLeft() ? -step : step));
			return true;
		}
	}

	/** A number that Minecraft keeps between 0 and 1, and shows as up to this many hundred percent. */
	private final class Percent extends Slider {
		Percent(String name, String help, OptionInstance<Double> option, int hundreds) {
			super(name, help, () -> option.get() * 100 * hundreds, value -> FavoritesPage.this.set(option, value / 100 / hundreds), 0, 100 * hundreds, 1,
					value -> Math.round(value) == 0 && hundreds == 1 ? "Off" : Math.round(value) + "%");
		}
	}

	private final class Link extends Row {
		private static final String OPEN = "Open";
		private final String help;
		private final Supplier<Screen> screen;

		Link(String name, String help, Supplier<Screen> screen) {
			super(name);
			this.help = help;
			this.screen = screen;
		}

		@Override String help() {
			return help;
		}

		@Override String value() {
			return OPEN;
		}

		@Override void draw(Paint paint, Theme theme, float middle, float light, int mouseX) {
			button(paint, theme, right, middle, light, OPEN);
		}

		@Override void click(double x) {
			Game.setScreen(screen.get());
		}

		@Override boolean key(KeyEvent event) {
			if (!event.isSelection()) return false;
			click(0);
			return true;
		}
	}

	private static void button(Paint paint, Theme theme, int right, float middle, float light, String label) {
		float left = right - CONTROL - 4, width = CONTROL, height = ROW - 2;
		paint.round(left, middle - height / 2, width, height, 4, Paint.mix(Theme.alpha(theme.text, 20), theme.accent, light));
		paint.centered(paint.fit(label, Shapes.TEXT, false, width - 8), left + width / 2, middle, Shapes.TEXT, false, Paint.mix(theme.text, theme.onAccent, light));
	}

	/** A feature of the client, with the same dots and right click as on its tile. */
	private final class Mod extends Row {
		private final Module module;
		/** Whether there are dots that open settings. */
		private final boolean dots;
		private final Motion on = new Motion();

		Mod(Module module) {
			super(Icons.label(module));
			this.module = module;
			dots = MenuScreen.hasSettings(module);
		}

		@Override String help() {
			return menu.description(module);
		}

		@Override String value() {
			return module.on() ? "On" : "Off";
		}

		private int dots() {
			return right - 4 - SWITCH - 4 - DOTS;
		}

		@Override void draw(Paint paint, Theme theme, float middle, float light, int mouseX) {
			Shapes.toggle(paint, theme, right - 4 - SWITCH, middle - Shapes.SWITCH_HEIGHT / 2F, on.at(module.on()));
			if (!dots) return;
			boolean over = light > 0 && mouseX >= dots() - 2 && mouseX < right - 4 - SWITCH - 2;
			Shapes.dots(paint, dots() + 2, middle, over ? theme.accent : Paint.mix(Theme.alpha(theme.dim, 150), theme.text, light));
		}

		@Override void click(double x) {
			if (dots && x >= dots() - 2 && x < right - 4 - SWITCH - 2) menu.openSettings(module);
			else menu.toggle(module);
		}

		@Override boolean key(KeyEvent event) {
			if (!event.isSelection() && !(module.enabled.get() ? event.isLeft() : event.isRight())) return false;
			menu.toggle(module);
			return true;
		}
	}

	private final class ZoomKey extends Row {
		ZoomKey() {
			super("Zoom key");
		}

		@Override String help() {
			return menu.description(Modules.ZOOM);
		}

		@Override String value() {
			if (waiting) return "> ? <";
			return PneumonoClient.ZOOM_KEY.isUnbound() ? "Not set" : PneumonoClient.ZOOM_KEY.getTranslatedKeyMessage().getString();
		}

		@Override void draw(Paint paint, Theme theme, float middle, float light, int mouseX) {
			button(paint, theme, right, middle, waiting ? 1 : light, value());
		}

		@Override void click(double x) {
			waiting = true;
		}

		@Override boolean key(KeyEvent event) {
			if (!event.isSelection()) return false;
			waiting = true;
			return true;
		}
	}
}
