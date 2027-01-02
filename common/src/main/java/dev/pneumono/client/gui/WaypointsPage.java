package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.waypoint.WaypointMarks;
import dev.pneumono.core.Theme;
import dev.pneumono.core.Waypoint;
import dev.pneumono.core.Waypoint.Spot;
import dev.pneumono.core.Waypoints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The waypoints of this world, with a section for each dimension. A click on one opens it, and its switch hides or shows it. */
final class WaypointsPage {
	/** The height of the sections, and of a waypoint with the gap below it. */
	private static final int TOP = 24, SECTION = 18, ROW = 26, GAP = 4;
	private static final int DOTS = 14, SWITCH_AREA = Shapes.SWITCH_WIDTH + 12;

	private enum Section {
		OVERWORLD("Overworld", WaypointMarks.OVERWORLD, Items.GRASS_BLOCK), NETHER("Nether", WaypointMarks.NETHER, Items.NETHERRACK), END("The End", WaypointMarks.END, Items.END_STONE);

		private final String label;
		private final String dimension;
		private final Item item;
		private ItemStack picture;

		Section(String label, String dimension, Item item) {
			this.label = label;
			this.dimension = dimension;
			this.item = item;
		}

		/** Servers and packs can have dimensions of their own. Those are with the Overworld. */
		static Section of(String dimension) {
			return dimension.equals(WaypointMarks.NETHER) ? NETHER : dimension.equals(WaypointMarks.END) ? END : OVERWORLD;
		}
	}

	private static final class Row {
		final Waypoint waypoint;
		final Motion light = new Motion(), on = new Motion();
		KeyStop stop;
		String place = "", distance = "";

		Row(Waypoint waypoint) {
			this.waypoint = waypoint;
		}
	}

	private final MenuScreen menu;
	private final List<KeyStop> stops = new ArrayList<>(), sectionStops = new ArrayList<>();
	private final Motion[] sectionLights = {new Motion(), new Motion(), new Motion()};
	private final Motion pill = new Motion(), switchOn = new Motion();
	private List<Row> rows = List.of();
	private KeyStop switchStop, dotsStop;
	/** The one the player looks at. At first that is where they are. */
	private Section section;
	private int left, right, top, sectionWidth, visible, first;

	WaypointsPage(MenuScreen menu) {
		this.menu = menu;
	}

	/** Looks up which waypoints there are. Call {@link #layOut} and {@link #place} next. */
	void refresh() {
		Waypoints points = Modules.WAYPOINTS.points();
		String here = Modules.WAYPOINTS.dimension();
		if (section == null) section = Section.of(here);
		List<Row> next = new ArrayList<>();
		Vec3 player = Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.position();
		if (points != null) for (Waypoint w : points.all()) {
			if (Section.of(w.dimension) != section) continue;
			Row row = new Row(w);
			Spot at = w.at();
			row.place = at.x() + ", " + at.y() + ", " + at.z();
			if (player != null && w.dimension.equals(here)) row.distance = Math.round(player.distanceTo(new Vec3(at.x() + 0.5, at.y() + 0.5, at.z() + 0.5))) + " m";
			next.add(row);
		}
		rows = next;
		stops.clear();
		sectionStops.clear();
		for (Section s : Section.values()) sectionStops.add(new KeyStop(0, 0, 0, 0, () -> s.label + (s == section ? ", open" : ""), event -> selects(event, () -> open(s))));
		stops.addAll(sectionStops);
		stops.add(switchStop = new KeyStop(0, 0, 0, 0, () -> "Waypoints" + (Modules.WAYPOINTS.on() ? ": On" : ": Off"), event -> selects(event, () -> menu.toggle(Modules.WAYPOINTS))));
		stops.add(dotsStop = new KeyStop(0, 0, 0, 0, () -> "Waypoints settings", event -> selects(event, () -> menu.openSettings(Modules.WAYPOINTS))));
		for (Row row : rows) stops.add(row.stop = new KeyStop(0, 0, 0, 0, () -> row.waypoint.name() + ", " + row.place + (row.waypoint.shown() ? ", shown" : ", hidden"), event -> {
			// Enter opens it. Left and right are its switch, as in the settings.
			if (!event.isLeft() && !event.isRight()) return selects(event, () -> edit(row));
			show(row.waypoint, event.isRight());
			return true;
		}));
	}

	private static Waypoints points() {
		return Modules.WAYPOINTS.points();
	}

	private static boolean selects(KeyEvent event, Runnable run) {
		if (!event.isSelection()) return false;
		run.run();
		return true;
	}

	void layOut(int left, int right, int body) {
		this.left = left;
		this.right = right;
		visible = (body - TOP + GAP) / ROW;
		sectionWidth = Math.min(84, (right - left - SWITCH_AREA - DOTS) / Section.values().length);
	}

	int rows() {
		return rows.size();
	}

	int visible() {
		return visible;
	}

	/** Puts the waypoints on the screen, starting with this one. */
	void place(int top, int first) {
		this.top = top;
		this.first = first;
		// A menu that another one just replaced may never have had this page.
		if (switchStop == null) return;
		for (int i = 0; i < sectionStops.size(); i++) put(sectionStops.get(i), left + i * sectionWidth, top, sectionWidth - 2, SECTION);
		put(switchStop, switchLeft() - 2, top + 1, Shapes.SWITCH_WIDTH + 4, SECTION - 2);
		put(dotsStop, dotsLeft(), top + 1, DOTS, SECTION - 2);
		for (int i = 0; i < rows.size(); i++) put(rows.get(i).stop, left, y(i), right - left, ROW - GAP);
	}

	private static void put(KeyStop stop, int x, int y, int width, int height) {
		stop.setX(x);
		stop.setY(y);
		stop.setWidth(width);
		stop.setHeight(height);
	}

	List<KeyStop> stops() {
		return stops;
	}

	/** The first waypoint to show so that this can be seen. */
	int firstFor(GuiEventListener focused) {
		for (int i = 0; i < rows.size(); i++) if (rows.get(i).stop == focused) return Math.clamp(first, Math.max(0, i - visible + 1), i);
		return first;
	}

	private int y(int i) {
		return top + TOP + (i - first) * ROW;
	}

	private int switchLeft() {
		return right - DOTS - 4 - Shapes.SWITCH_WIDTH;
	}

	private int dotsLeft() {
		return right - DOTS;
	}

	/** Returns what the thing under the mouse or chosen with the keyboard does, or null. */
	String draw(Paint paint, Theme theme, float sink, int mouseX, int mouseY) {
		String help = null;
		paint.round(left, top, Section.values().length * sectionWidth - 2, SECTION, 5, Theme.alpha(theme.text, 10));
		float at = pill.follow(left + section.ordinal() * sectionWidth);
		paint.round(at, top, sectionWidth - 2, SECTION, 5, Theme.alpha(theme.accent, 60));
		paint.ring(at, top, sectionWidth - 2, SECTION, 5, theme.accent);
		for (Section s : Section.values()) {
			float x = left + s.ordinal() * sectionWidth, room = sectionWidth - 2, icon = Game.itemsReady() ? 15 : 0;
			boolean chosen = sectionStops.get(s.ordinal()).chosen();
			float light = sectionLights[s.ordinal()].go(chosen || overSection(mouseX, mouseY) == s);
			if (chosen) paint.ring(x, top, room, SECTION, 5, theme.text);
			String label = paint.fit(s.label, Shapes.TEXT, s == section, room - 10 - icon);
			float wide = paint.width(label, Shapes.TEXT, s == section);
			paint.text(label, x + (room - wide - icon) / 2 + icon, top + SECTION / 2F, Shapes.TEXT, s == section, Paint.mix(theme.dim, theme.text, s == section ? 1 : light));
		}
		boolean overSwitch = switchStop.chosen() || over(mouseX, mouseY, switchLeft() - 4, top, Shapes.SWITCH_WIDTH + 8, SECTION), overDots = dotsStop.chosen() || over(mouseX, mouseY, dotsLeft(), top, DOTS, SECTION);
		if (switchStop.chosen()) paint.ring(switchLeft() - 2, top + 1.5F, Shapes.SWITCH_WIDTH + 4, Shapes.SWITCH_HEIGHT + 4, 7, theme.text);
		Shapes.toggle(paint, theme, switchLeft(), top + (SECTION - Shapes.SWITCH_HEIGHT) / 2F, switchOn.at(Modules.WAYPOINTS.on()));
		Shapes.dots(paint, dotsLeft() + 4, top + SECTION / 2F, overDots ? theme.accent : theme.dim);
		if (overSwitch) help = Modules.WAYPOINTS.on() ? "Waypoints are on. Click to hide all of them and switch the key off." : "Waypoints are off. Click to switch them on.";
		if (overDots) help = "Settings, such as if they show through walls.";
		for (int i = first; i < Math.min(rows.size(), first + visible); i++) {
			Row row = rows.get(i);
			boolean toggles = overToggle(mouseX, mouseY, i), lit = row.stop.chosen() || over(mouseX, mouseY, left, y(i), right - left, ROW - GAP);
			float light = row.light.go(lit), on = row.on.at(row.waypoint.shown()), y = y(i) + sink, middle = y + (ROW - GAP) / 2F;
			paint.round(left, y, right - left, ROW - GAP, 5, Theme.alpha(theme.text, 10 + Math.round(9 * light)));
			paint.ring(left, y, right - left, ROW - GAP, 5, Paint.mix(Theme.alpha(theme.text, 20), Theme.alpha(theme.text, 150), light));
			int tint = 0xFF000000 | row.waypoint.tint().rgb;
			paint.round(left + 7, middle - 5, 10, 10, 3, Theme.alpha(tint, 90 + Math.round(165 * on)));
			float end = right - SWITCH_AREA - 4, placeWidth = paint.width(row.place, Shapes.TEXT, false), placeLeft = end - placeWidth;
			paint.text(row.place, placeLeft, middle, Shapes.TEXT, false, Paint.mix(theme.dim, theme.text, 0.6F * on));
			float nameRight = placeLeft - 10;
			if (!row.distance.isEmpty() && right - left > 300) {
				// In a column of its own, so that they are below each other.
				float column = Math.min(placeLeft - 10, end - 100);
				paint.text(row.distance, column - paint.width(row.distance, Shapes.SMALL, false), middle, Shapes.SMALL, false, theme.dim);
				nameRight = column - 44;
			}
			paint.text(paint.fit(row.waypoint.name(), Shapes.TEXT, true, nameRight - left - 24), left + 24, middle, Shapes.TEXT, true, Paint.mix(theme.dim, theme.text, on));
			Shapes.toggle(paint, theme, right - 8 - Shapes.SWITCH_WIDTH, middle - Shapes.SWITCH_HEIGHT / 2F, on);
			if (lit) help = toggles ? row.waypoint.shown() ? "Click to hide it." : "Click to show it." : "Click to change its name, color or coordinates.";
		}
		if (rows.isEmpty()) {
			float middle = (left + right) / 2F, y = top + TOP + 40;
			paint.centered(points() == null ? "Join a world to see its waypoints" : "No waypoints here yet", middle, y, Shapes.TEXT, true, theme.text);
			if (points() != null) paint.centered(hint(), middle, y + 13, Shapes.TEXT, false, theme.dim);
		}
		return help;
	}

	/** How to make one. */
	static String hint() {
		if (PneumonoClient.WAYPOINT_KEY.isUnbound()) return "Pick a key for it below. It marks the block that you look at.";
		return "Look at a block and press " + PneumonoClient.WAYPOINT_KEY.getTranslatedKeyMessage().getString() + " to mark it, or hold it and look around to mark more.";
	}

	/** The blocks next to the names of the sections. They are the game's own pictures, so this is not part of {@link #draw}. */
	void drawPictures(Draw draw) {
		if (!Game.itemsReady() || Paint.screenFade() < 0.6F) return;
		Paint paint = Paint.on(draw);
		float[] x = new float[Section.values().length];
		for (Section s : Section.values()) {
			float room = sectionWidth - 2, wide = paint.width(paint.fit(s.label, Shapes.TEXT, s == section, room - 25), Shapes.TEXT, s == section);
			x[s.ordinal()] = left + s.ordinal() * sectionWidth + (room - wide - 15) / 2;
		}
		paint.done();
		for (Section s : Section.values()) {
			if (s.picture == null) s.picture = new ItemStack(s.item);
			draw.push(x[s.ordinal()], top + (SECTION - 11) / 2F, 11 / 16F);
			draw.item(s.picture, 0, 0);
			draw.pop();
		}
	}

	private static boolean over(double x, double y, int left, int top, int width, int height) {
		return x >= left && x < left + width && y >= top && y < top + height;
	}

	private Section overSection(double x, double y) {
		for (Section s : Section.values()) if (over(x, y, left + s.ordinal() * sectionWidth, top, sectionWidth, SECTION)) return s;
		return null;
	}

	private boolean overToggle(double x, double y, int i) {
		return over(x, y, right - SWITCH_AREA, y(i), SWITCH_AREA, ROW - GAP);
	}

	boolean clicked(MouseButtonEvent event) {
		boolean rightButton = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (!rightButton && event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		Section s = overSection(event.x(), event.y());
		if (s != null) open(s);
		else if (over(event.x(), event.y(), switchLeft() - 4, top, Shapes.SWITCH_WIDTH + 8, SECTION)) menu.toggle(Modules.WAYPOINTS);
		else if (over(event.x(), event.y(), dotsLeft(), top, DOTS, SECTION)) menu.openSettings(Modules.WAYPOINTS);
		for (int i = first; i < Math.min(rows.size(), first + visible); i++) {
			if (!over(event.x(), event.y(), left, y(i), right - left, ROW - GAP)) continue;
			Waypoint w = rows.get(i).waypoint;
			if (!rightButton && overToggle(event.x(), event.y(), i)) show(w, !w.shown());
			else edit(rows.get(i));
			return true;
		}
		return s != null;
	}

	private void open(Section s) {
		if (s == section) return;
		section = s;
		menu.waypointsChanged("");
		menu.setFocused(sectionStops.get(s.ordinal()));
	}

	/** The server can send the player to another world while the menu is open. Then there are none for a moment. */
	private static void show(Waypoint waypoint, boolean shown) {
		if (points() != null) points().show(waypoint, shown);
	}

	private void edit(Row row) {
		if (points() == null) return;
		Game.setScreen(new WaypointScreen(menu, row.waypoint, row.waypoint.dimension));
	}

	/** A new one by its coordinates, in the section that is open. */
	void create() {
		if (points() == null) return;
		String here = Modules.WAYPOINTS.dimension();
		Game.setScreen(new WaypointScreen(menu, null, Section.of(here) == section ? here : section.dimension));
	}
}
