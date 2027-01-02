package dev.pneumono.core;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.SequencedSet;

/** Blocks that the player marked and that belong together, with a name and a color. Change one only through {@link Waypoints}. */
public final class Waypoint {
	/** More than this is no place any more, and would cost too much to draw. */
	public static final int MOST_BLOCKS = 4096;
	public static final int LONGEST_NAME = 32;

	/** A block in the world. */
	public record Spot(int x, int y, int z) {
		/** As far as a Minecraft world can go. */
		public static final int FARTHEST = 30_000_000, HIGHEST = 2047;

		public static boolean possible(int x, int y, int z) {
			return Math.abs((long) x) <= FARTHEST && Math.abs((long) z) <= FARTHEST && Math.abs((long) y) <= HIGHEST;
		}

		Spot plus(int dx, int dy, int dz) {
			return new Spot(x + dx, y + dy, z + dz);
		}
	}

	/** The colors to pick from. All of them stand out from grass, stone, sand, snow and the sky. */
	public enum Tint {
		RED(0xFF4B4B), ORANGE(0xFF9A3D), YELLOW(0xFFE14A), GREEN(0x58E06A), CYAN(0x45E3E6), BLUE(0x4C8DFF), PURPLE(0xB06BFF), PINK(0xFF74C8), WHITE(0xFFFFFF);

		public final int rgb;

		Tint(int rgb) {
			this.rgb = rgb;
		}
	}

	/** Such as minecraft:overworld. */
	public final String dimension;
	String name;
	Tint tint;
	boolean shown = true;
	/** The first one gives the waypoint its coordinates. */
	final LinkedHashSet<Spot> spots = new LinkedHashSet<>();
	private WaypointShape shape;

	Waypoint(String dimension, String name, Tint tint) {
		this.dimension = dimension;
		this.name = name;
		this.tint = tint;
	}

	public String name() {
		return name;
	}

	public Tint tint() {
		return tint;
	}

	public boolean shown() {
		return shown;
	}

	public SequencedSet<Spot> spots() {
		return Collections.unmodifiableSequencedSet(spots);
	}

	public Spot at() {
		return spots.getFirst();
	}

	/** What to draw. Worked out once after each change. */
	public WaypointShape shape() {
		if (shape == null) shape = new WaypointShape(spots);
		return shape;
	}

	void changed() {
		shape = null;
	}

	/** Whether one of its blocks is this close, also diagonally. */
	boolean near(Spot spot, int steps) {
		for (int x = -steps; x <= steps; x++) for (int y = -steps; y <= steps; y++) for (int z = -steps; z <= steps; z++) if (spots.contains(spot.plus(x, y, z))) return true;
		return false;
	}
}
