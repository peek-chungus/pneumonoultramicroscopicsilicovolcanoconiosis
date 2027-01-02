package dev.pneumono.test;

import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The text that the client drew last, and where, so that a test can check it by numbers. The probes in the mixin package fill it in. */
public final class Drawn {
	/** Edges in GUI pixels. Covered means that a part of it was painted over later. */
	public record Text(String text, double left, double top, double right, double bottom, boolean covered) {
		boolean overlaps(double x1, double y1, double x2, double y2) {
			return left < x2 && x1 < right && top < y2 && y1 < bottom;
		}

		boolean overlaps(Text o) {
			return overlaps(o.left, o.top, o.right, o.bottom);
		}

		/** With half a pixel to spare for rounding. */
		boolean inside(double x1, double y1, double x2, double y2) {
			return left > x1 - 0.5 && top > y1 - 0.5 && right < x2 + 0.5 && bottom < y2 + 0.5;
		}
	}

	private record Pose(double x, double y, double scale) {}

	private record Area(double left, double top, double right, double bottom) {
		/** The part of this inside the area that may show, or null. */
		Area visible() {
			Area a = AREAS.peek();
			if (a == null) return this;
			Area part = new Area(Math.max(left, a.left), Math.max(top, a.top), Math.min(right, a.right), Math.min(bottom, a.bottom));
			return part.left < part.right && part.top < part.bottom ? part : null;
		}
	}

	private static final Deque<Pose> POSES = new ArrayDeque<>(List.of(new Pose(0, 0, 1)));
	private static final Deque<Area> AREAS = new ArrayDeque<>();
	private static List<Text> now;
	private static List<Text> screen = List.of();
	private static List<Text> hud = List.of();

	public static boolean seenBefore;
	/** How often the client painted something of its own. */
	public static int painted;

	private Drawn() {}

	/** On the open screen, in its last picture. */
	static List<Text> onScreen() {
		return screen;
	}

	static List<Text> onHud() {
		return hud;
	}

	public static void start() {
		now = new ArrayList<>();
	}

	public static void endScreen() {
		screen = now;
		now = null;
	}

	public static void endHud() {
		hud = now;
		now = null;
	}

	public static void text(String text, int x, int y) {
		// The font leaves one empty pixel after the last letter.
		if (!seenBefore) text(text, x, y, x + Minecraft.getInstance().font.width(text) - 1, y + 8);
	}

	public static void text(String text, float x1, float y1, float x2, float y2) {
		if (now == null || text.isBlank()) return;
		Area a = area(x1, y1, x2, y2).visible();
		if (a != null) now.add(new Text(text, a.left, a.top, a.right, a.bottom, false));
	}

	public static void fill(float x1, float y1, float x2, float y2, int color) {
		if (now == null || color >>> 24 < 255) return;
		Area a = area(x1, y1, x2, y2).visible();
		if (a == null) return;
		now.removeIf(t -> t.inside(a.left, a.top, a.right, a.bottom));
		now.replaceAll(t -> t.overlaps(a.left, a.top, a.right, a.bottom) ? new Text(t.text, t.left, t.top, t.right, t.bottom, true) : t);
	}

	private static Area area(float x1, float y1, float x2, float y2) {
		Pose p = POSES.peek();
		return new Area(p.x + x1 * p.scale, p.y + y1 * p.scale, p.x + x2 * p.scale, p.y + y2 * p.scale);
	}

	public static void push(float x, float y, float scale) {
		Pose p = POSES.peek();
		POSES.push(new Pose(p.x + x * p.scale, p.y + y * p.scale, p.scale * scale));
	}

	public static void pop() {
		POSES.pop();
	}

	public static void clip(int x1, int y1, int x2, int y2) {
		AREAS.push(area(x1, y1, x2, y2));
	}

	public static void unclip() {
		AREAS.pop();
	}
}
