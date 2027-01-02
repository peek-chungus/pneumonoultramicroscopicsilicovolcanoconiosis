package dev.pneumono.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pneumono.core.Waypoint.Spot;
import dev.pneumono.core.Waypoint.Tint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The waypoints of one world or server, and how the mark key changes them. A short press marks the block that the player looks at, or
 * takes its mark away. While the key is held, every block that they look at joins the same waypoint. Blocks that touch a waypoint join it,
 * and so does everything after a start on one of its blocks. Anything else is a new waypoint.
 */
public final class Waypoints {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	/** How far a block may be from the rest of its waypoint while the key is held. What is behind a tree is not a part of it. */
	static final int GAP = 3;

	private final List<Waypoint> all = new ArrayList<>();
	/** What this version can't read, such as from a newer client. It is written back as it was. */
	private final List<JsonElement> unreadable = new ArrayList<>();
	/** What was deleted last. */
	private List<Waypoint> deleted = List.of();
	private int changes;

	/** The waypoint that the held key adds to, or null. */
	private Waypoint target;
	/** The marked block where the key went down, while nobody knows if the player wants to unmark it or to add to its waypoint. */
	private Spot start;

	public List<Waypoint> all() {
		return Collections.unmodifiableList(all);
	}

	/** Goes up with everything that has to be saved. */
	public int changes() {
		return changes;
	}

	public List<Waypoint> in(String dimension) {
		return all.stream().filter(w -> w.dimension.equals(dimension)).toList();
	}

	/** The mark key went down, or it is still down. The block is null if the player looks at none. */
	public void mark(String dimension, Spot spot) {
		if (spot == null || !Spot.possible(spot.x(), spot.y(), spot.z())) return;
		if (target != null && !target.dimension.equals(dimension)) release();
		if (target == null) begin(dimension, spot);
		else if (!spot.equals(start)) {
			start = null;
			if (find(dimension, spot) == null && target.near(spot, GAP)) add(target, spot);
		}
	}

	private void begin(String dimension, Spot spot) {
		target = find(dimension, spot);
		if (target != null) {
			// Nobody can unmark what they don't see, so it comes back.
			if (target.shown) start = spot;
			else show(target, true);
			return;
		}
		target = all.stream().filter(w -> w.shown && w.dimension.equals(dimension) && w.spots.size() < Waypoint.MOST_BLOCKS && w.near(spot, 1)).findFirst().orElse(null);
		if (target == null) target = create(dimension, freeName(), freeTint(dimension), spot);
		else add(target, spot);
	}

	/** Whether the mark key is down. */
	public boolean marking() {
		return target != null;
	}

	/** The mark key is up again. */
	public void release() {
		if (start != null && target != null) {
			target.spots.remove(start);
			target.changed();
			changes++;
			if (target.spots.isEmpty()) all.remove(target);
		}
		target = null;
		start = null;
	}

	private Waypoint find(String dimension, Spot spot) {
		for (Waypoint w : all) if (w.dimension.equals(dimension) && w.spots.contains(spot)) return w;
		return null;
	}

	private void add(Waypoint w, Spot spot) {
		if (w.spots.size() >= Waypoint.MOST_BLOCKS || !w.spots.add(spot)) return;
		w.changed();
		changes++;
	}

	public Waypoint create(String dimension, String name, Tint tint, Spot spot) {
		Waypoint w = new Waypoint(dimension, clean(name), tint);
		w.spots.add(spot);
		all.add(w);
		changes++;
		return w;
	}

	/** The next "Waypoint 1" that is not taken. */
	public String freeName() {
		for (int i = 1; ; i++) {
			String name = "Waypoint " + i;
			if (all.stream().noneMatch(w -> w.name.equals(name))) return name;
		}
	}

	/** The color that is used the least there, so that two waypoints next to each other differ. */
	public Tint freeTint(String dimension) {
		int[] used = new int[Tint.values().length];
		for (Waypoint w : all) if (w.dimension.equals(dimension)) used[w.tint.ordinal()]++;
		Tint best = Tint.values()[0];
		for (Tint tint : Tint.values()) if (used[tint.ordinal()] < used[best.ordinal()]) best = tint;
		return best;
	}

	public void show(Waypoint w, boolean shown) {
		if (w.shown == shown) return;
		w.shown = shown;
		changes++;
	}

	public void edit(Waypoint w, String name, Tint tint) {
		if (w.name.equals(clean(name)) && w.tint == tint) return;
		w.name = clean(name);
		w.tint = tint;
		changes++;
	}

	/** Moves all of its blocks, so that the first one is there. Returns false if some would leave the world. */
	public boolean move(Waypoint w, Spot to) {
		Spot from = w.at();
		if (from.equals(to)) return true;
		List<Spot> moved = new ArrayList<>();
		for (Spot s : w.spots) {
			long x = (long) s.x() - from.x() + to.x(), y = (long) s.y() - from.y() + to.y(), z = (long) s.z() - from.z() + to.z();
			if (x != (int) x || y != (int) y || z != (int) z || !Spot.possible((int) x, (int) y, (int) z)) return false;
			moved.add(new Spot((int) x, (int) y, (int) z));
		}
		w.spots.clear();
		w.spots.addAll(moved);
		w.changed();
		changes++;
		return true;
	}

	/** Deletes these. {@link #undo} brings them back. */
	public void delete(List<Waypoint> which) {
		if (which.isEmpty()) return;
		deleted = List.copyOf(which);
		all.removeAll(deleted);
		target = null;
		start = null;
		changes++;
	}

	public boolean canUndo() {
		return !deleted.isEmpty();
	}

	public void undo() {
		all.addAll(deleted);
		if (!deleted.isEmpty()) changes++;
		deleted = List.of();
	}

	private static String clean(String name) {
		StringBuilder out = new StringBuilder();
		name.strip().codePoints().filter(c -> c >= ' ' && c != 127 && c != '§').limit(Waypoint.LONGEST_NAME).forEach(out::appendCodePoint);
		return out.isEmpty() ? "Waypoint" : out.toString();
	}

	public String save() {
		JsonArray list = new JsonArray();
		for (Waypoint w : all) {
			JsonObject o = new JsonObject();
			o.addProperty("name", w.name);
			o.addProperty("color", w.tint.name().toLowerCase(Locale.ROOT));
			o.addProperty("dimension", w.dimension);
			o.addProperty("shown", w.shown);
			JsonArray blocks = new JsonArray();
			for (Spot s : w.spots) {
				blocks.add(s.x());
				blocks.add(s.y());
				blocks.add(s.z());
			}
			o.add("blocks", blocks);
			list.add(o);
		}
		unreadable.forEach(list::add);
		JsonObject root = new JsonObject();
		root.add("waypoints", list);
		return GSON.toJson(root);
	}

	/** Throws a RuntimeException if this is no file of waypoints at all. One that is damaged does not cost the player the others. */
	public static Waypoints load(String text) {
		Waypoints out = new Waypoints();
		for (JsonElement element : JsonParser.parseString(text).getAsJsonObject().getAsJsonArray("waypoints")) {
			try {
				out.all.add(read(element.getAsJsonObject()));
			} catch (RuntimeException e) {
				out.unreadable.add(element);
			}
		}
		return out;
	}

	private static Waypoint read(JsonObject o) {
		Waypoint w = new Waypoint(o.get("dimension").getAsString(), clean(o.get("name").getAsString()), Tint.valueOf(o.get("color").getAsString().toUpperCase(Locale.ROOT)));
		w.shown = o.get("shown").getAsBoolean();
		JsonArray blocks = o.getAsJsonArray("blocks");
		if (blocks.isEmpty() || blocks.size() % 3 != 0 || blocks.size() > 3 * Waypoint.MOST_BLOCKS) throw new IllegalArgumentException("wrong number of blocks");
		for (int i = 0; i < blocks.size(); i += 3) {
			Spot spot = new Spot(blocks.get(i).getAsInt(), blocks.get(i + 1).getAsInt(), blocks.get(i + 2).getAsInt());
			if (!Spot.possible(spot.x(), spot.y(), spot.z())) throw new IllegalArgumentException("outside of the world");
			w.spots.add(spot);
		}
		return w;
	}
}
