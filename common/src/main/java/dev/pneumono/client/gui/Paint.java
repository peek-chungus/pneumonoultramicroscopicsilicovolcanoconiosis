package dev.pneumono.client.gui;

import dev.pneumono.client.Look;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.PaintPage;
import dev.pneumono.client.platform.Quads;
import dev.pneumono.core.Outline;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Smooth shapes, pictures and letters for the client's screens. Every one is drawn once in exactly the size it has on this
 * monitor and kept in one big picture. So all that a screen shows goes to the graphics card at once, in the order it was painted.
 * Places and sizes are in the units of the {@link Draw} it paints on, and end on whole dots of the monitor.
 */
public final class Paint {
	private static final Paint SHARED = new Paint();
	/** The dots around each shape repeat its edge, so that nothing of its neighbors shows. */
	private static final int GAP = 1;
	/** Soft shapes need few dots. Each of theirs is this many on the monitor. */
	private static final int SOFT = 4;
	/** In dots. Larger ones get stretched, or a few of them would fill the big picture. */
	private static final int LARGEST_ICON = 200;
	private static final int SOLID = 0, CORNER = 1, RING = 2, GLOW = 3, ICON = 4, QUIET = 5, REGULAR = 6, BOLD = 7;

	/** Where a shape is in the big picture. For letters, also where it goes. */
	private record Spot(int x, int y, int width, int height, int left, int top) {}

	private record Part(boolean quiet, boolean filled, Outline outline) {}

	private record Label(String text, float x, float middle, float size, int color) {}

	private final Map<String, Integer> iconNumbers = new HashMap<>();
	private final List<List<Part>> icons = new ArrayList<>();
	private final Long2ObjectOpenHashMap<Spot> spots = new Long2ObjectOpenHashMap<>();
	private PaintPage page;
	/** The one before. What was painted with it in this frame still needs it. */
	private PaintPage retired;
	private boolean full;
	private int shelfX;
	private int shelfY;
	private int shelfHeight;

	private Draw draw;
	/** Dots of the monitor for each unit. */
	private float dots;
	private float alpha = 1;
	/** The same for everything on the screen, while that comes up. */
	private static float screen = 1;
	private float[] places = new float[1024];
	private int[] colors = new int[256];
	private int count;
	/** What was shown last, to show it again. The boxes of the HUD are the same in nearly every frame. */
	private Quads shown;
	private PaintPage shownPage;
	private float[] shownPlaces = {};
	private int[] shownColors = {};
	/** Texts in the game's own font. They are drawn after the shapes. */
	private final List<Label> labels = new ArrayList<>();

	private Paint() {
		try (BufferedReader in = new BufferedReader(new InputStreamReader(Paint.class.getResourceAsStream("/assets/pneumono/icons.txt"), StandardCharsets.UTF_8))) {
			for (String line; (line = in.readLine()) != null; ) if (!line.isBlank() && !line.startsWith("#")) readIcon(line);
		} catch (IOException e) {
			throw new IllegalStateException("The client's pictures can't be read", e);
		}
	}

	private void readIcon(String line) {
		String[] pieces = line.split("\\|");
		List<Part> parts = new ArrayList<>();
		for (int i = 1; i < pieces.length; i++) {
			String path = pieces[i].strip();
			boolean quiet = path.startsWith("~");
			if (quiet) path = path.substring(1).strip();
			boolean filled = path.startsWith("*");
			if (filled) path = path.substring(1).strip();
			parts.add(new Part(quiet, filled, Outline.of(path)));
		}
		iconNumbers.put(pieces[0].strip(), icons.size());
		icons.add(List.copyOf(parts));
	}

	/** Starts to paint. Nothing shows before {@link #done}. */
	public static Paint on(Draw draw) {
		Paint paint = SHARED;
		paint.draw = draw;
		paint.dots = draw.dots();
		paint.alpha = 1;
		paint.count = 0;
		paint.labels.clear();
		if (paint.page == null || paint.full) paint.startPage();
		return paint;
	}

	private void startPage() {
		if (retired != null) retired.close();
		retired = page;
		page = new PaintPage("pneumono:shapes", PaintPage.SIDE, PaintPage.SIDE);
		full = false;
		spots.clear();
		shelfX = shelfY = shelfHeight = 0;
	}

	/** Everything after this is this much see-through, from 0 to 1. For things that fade in. */
	public Paint fade(float visible) {
		alpha = Math.clamp(visible, 0, 1);
		return this;
	}

	/** Lets a whole screen come up softly. */
	public static void fadeScreen(float visible) {
		screen = visible;
	}

	/** How much of the screen shows by now, for what is not drawn by this. */
	static float screenFade() {
		return screen;
	}

	/** Shows what was painted, below everything that is drawn later. */
	public void done() {
		if (count > 0) {
			if (page != shownPage || !Arrays.equals(places, 0, count * 8, shownPlaces, 0, shownPlaces.length) || !Arrays.equals(colors, 0, count * 2, shownColors, 0, shownColors.length)) {
				shownPage = page;
				shownPlaces = Arrays.copyOf(places, count * 8);
				shownColors = Arrays.copyOf(colors, count * 2);
				shown = new Quads(page, shownPlaces, shownColors);
			}
			draw.quads(shown, 1 / dots);
		}
		count = 0;
		for (Label label : labels) {
			float scale = pixelScale(label.size, dots);
			// The letters are 7 high, and the shadow is left out.
			draw.push(Math.round(label.x * dots) / dots, Math.round((label.middle - 3.5F * scale) * dots) / dots, scale);
			draw.plainText(label.text, 0, 0, label.color);
			draw.pop();
		}
		labels.clear();
	}

	/** Puts a panel of glass here, under everything that is painted. Returns false if there is no glass in this frame. */
	boolean glass(float x, float y, float width, float height, float corner) {
		return GlassPane.panel(draw, x, y, width, height, corner);
	}

	// Shapes

	public void rect(float x, float y, float width, float height, int color) {
		rect(x, y, width, height, color, color);
	}

	/** The color changes from the top to the bottom. */
	public void rect(float x, float y, float width, float height, int top, int bottom) {
		int left = dot(x), up = dot(y);
		piece(solid(), left, up, dot(x + width) - left, dot(y + height) - up, top, bottom);
	}

	/** Gone at one side, and all there at the other. */
	public void shade(float x, float y, float width, float height, boolean fromLeft, int color) {
		Spot s = spot(GLOW, 64, 1, 65, 65);
		float inside = s.x + s.width - 0.5F, row = s.y + s.height - 0.5F;
		add(dot(x), dot(y), dot(x + width), dot(y + height), fromLeft ? inside : s.x, row, fromLeft ? s.x : inside, row, color, color);
	}

	/** The thinnest line that is easy to see. */
	public float hair() {
		return Math.max(1, Math.round(dots * 0.4F)) / dots;
	}

	public void round(float x, float y, float width, float height, float corner, int color) {
		round(x, y, width, height, corner, color, color);
	}

	/** The color changes from the top to the bottom. */
	public void round(float x, float y, float width, float height, float corner, int top, int bottom) {
		int left = dot(x), up = dot(y), w = dot(x + width) - left, h = dot(y + height) - up;
		if (w <= 0 || h <= 0) return;
		int r = Math.min(dot(corner), Math.min(w, h) / 2);
		if (r <= 0) {
			piece(solid(), left, up, w, h, top, bottom);
			return;
		}
		Spot spot = spot(CORNER, 0, r, r, r);
		int upper = mix(top, bottom, r / (float) h), lower = mix(bottom, top, r / (float) h);
		corners(spot, left, up, w, h, r, top, upper, lower, bottom);
		piece(solid(), left + r, up, w - 2 * r, r, top, upper);
		piece(solid(), left, up + r, w, h - 2 * r, upper, lower);
		piece(solid(), left + r, up + h - r, w - 2 * r, r, lower, bottom);
	}

	/** Round on the left and straight on the right. */
	public void roundLeft(float x, float y, float width, float height, float corner, int color) {
		int left = dot(x), up = dot(y), w = dot(x + width) - left, h = dot(y + height) - up, r = Math.min(dot(corner), Math.min(w, h / 2));
		if (r <= 0) return;
		Spot s = spot(CORNER, 0, r, r, r);
		add(left, up, left + r, up + r, s.x, s.y, s.x + s.width, s.y + s.height, color, color);
		add(left, up + h - r, left + r, up + h, s.x, s.y + s.height, s.x + s.width, s.y, color, color);
		piece(solid(), left, up + r, r, h - 2 * r, color, color);
		piece(solid(), left + r, up, w - r, h, color, color);
	}

	/** Only the edge of it, just inside. */
	public void ring(float x, float y, float width, float height, float corner, int color) {
		ring(x, y, width, height, corner, hair(), color, color);
	}

	public void ring(float x, float y, float width, float height, float corner, float line, int top, int bottom) {
		int left = dot(x), up = dot(y), w = dot(x + width) - left, h = dot(y + height) - up, t = Math.max(1, dot(line));
		if (w <= 0 || h <= 0) return;
		int r = Math.max(t, Math.min(dot(corner), Math.min(w, h) / 2));
		int upper = mix(top, bottom, r / (float) h), lower = mix(bottom, top, r / (float) h);
		corners(spot(RING, t, r, r, r), left, up, w, h, r, top, upper, lower, bottom);
		piece(solid(), left + r, up, w - 2 * r, t, top, top);
		piece(solid(), left + r, up + h - t, w - 2 * r, t, bottom, bottom);
		piece(solid(), left, up + r, t, h - 2 * r, upper, lower);
		piece(solid(), left + w - t, up + r, t, h - 2 * r, upper, lower);
	}

	private void corners(Spot s, int left, int up, int w, int h, int r, int top, int upper, int lower, int bottom) {
		float u1 = s.x, u2 = s.x + s.width, v1 = s.y, v2 = s.y + s.height;
		add(left, up, left + r, up + r, u1, v1, u2, v2, top, upper);
		add(left + w - r, up, left + w, up + r, u2, v1, u1, v2, top, upper);
		add(left, up + h - r, left + r, up + h, u1, v2, u2, v1, lower, bottom);
		add(left + w - r, up + h - r, left + w, up + h, u2, v2, u1, v1, lower, bottom);
	}

	/** A soft shadow, or with a bright color a glow, that ends this far outside of the shape. */
	public void glow(float x, float y, float width, float height, float corner, float reach, int color) {
		int left = dot(x), up = dot(y), w = dot(x + width) - left, h = dot(y + height) - up;
		int far = Math.max(1, Math.round(reach * dots / SOFT)), r = Math.max(1, Math.round(corner * dots / SOFT));
		int size = far + r, side = Math.min(size * SOFT, Math.min(w, h) / 2 + far * SOFT);
		Spot s = spot(GLOW, far, r, size, size);
		left -= far * SOFT;
		up -= far * SOFT;
		w += 2 * far * SOFT;
		h += 2 * far * SOFT;
		corners(s, left, up, w, h, side, color, color, color, color);
		float edgeU = s.x + s.width - 0.5F, edgeV = s.y + s.height - 0.5F;
		int right = left + w - side, low = up + h - side;
		add(left + side, up, right, up + side, edgeU, s.y, edgeU, s.y + s.height, color, color);
		add(left + side, low, right, up + h, edgeU, s.y + s.height, edgeU, s.y, color, color);
		add(left, up + side, left + side, low, s.x, edgeV, s.x + s.width, edgeV, color, color);
		add(right, up + side, left + w, low, s.x + s.width, edgeV, s.x, edgeV, color, color);
		add(left + side, up + side, right, low, edgeU, edgeV, edgeU, edgeV, color, color);
	}

	// Pictures

	public boolean hasIcon(String name) {
		return iconNumbers.containsKey(name);
	}

	/** One of the pictures in icons.txt. Some of their lines have the second color. */
	public void icon(String name, float x, float y, float size, int color, int quiet) {
		icon(name, x, y, size, color, color, quiet, quiet);
	}

	/** Both colors change from the top to the bottom. */
	public void icon(String name, float x, float y, float size, int color, int low, int quiet, int quietLow) {
		Integer number = iconNumbers.get(name);
		if (number == null) return;
		int side = Math.max(1, dot(size)), left = dot(x), top = dot(y);
		int made = Math.min(side, LARGEST_ICON);
		piece(spot(QUIET, number, made, made, made), left, top, side, side, quiet, quietLow);
		piece(spot(ICON, number, made, made, made), left, top, side, side, color, low);
	}

	// Letters

	/** The game's own font only looks right if each of its squares is a whole number of dots. */
	private static float pixelScale(float size, float dots) {
		return Math.max(dots >= 2 ? 2 : 1, Math.round(size * dots / 9)) / dots;
	}

	private static boolean smooth(Letters font, String text) {
		return Modules.LOOK.smooth() && font.has(text);
	}

	public float width(String text, float size, boolean bold) {
		return width(text, size, bold, dots);
	}

	/** The same without painting, for finding places. */
	static float width(String text, float size, boolean bold, float dots) {
		Letters font = bold ? Letters.BOLD : Letters.REGULAR;
		if (!smooth(font, text)) return Draw.width(Minecraft.getInstance().font, text) * pixelScale(size, dots);
		return font.width(text) * Math.round(size * dots) / dots;
	}

	/** Writes a line whose capital letters have their middle at this height. Returns where it ends. */
	public float text(String text, float x, float middle, float size, boolean bold, int color) {
		Letters font = bold ? Letters.BOLD : Letters.REGULAR;
		if (!smooth(font, text)) {
			labels.add(new Label(text, x, middle, size, faded(color)));
			return x + draw.textWidth(text) * pixelScale(size, dots);
		}
		int high = Math.round(size * dots), line = Math.round(middle * dots + high * Letters.CAPITAL / 2);
		float at = dot(x);
		for (int i = 0; i < text.length(); i++) {
			Spot s = letter(font, text.charAt(i), high);
			if (s.width > 0) piece(s, Math.round(at) + s.left, line + s.top, s.width, s.height, color, color);
			at += font.next(text, i) * high;
		}
		return at / dots;
	}

	public void centered(String text, float x, float middle, float size, boolean bold, int color) {
		text(text, x - width(text, size, bold) / 2, middle, size, bold, color);
	}

	/** The text, or as much of it as fits. */
	public String fit(String text, float size, boolean bold, float room) {
		return fit(text, size, bold, room, dots);
	}

	/** The same without painting. */
	static String fit(String text, float size, boolean bold, float room, float dots) {
		if (width(text, size, bold, dots) <= room) return text;
		Shortened known = SHORTENED.get(text);
		if (known != null && known.size == size && known.bold == bold && known.room == room && known.dots == dots && known.font == Modules.LOOK.font.get()) return known.text;
		int end = text.length();
		while (end > 0 && width(text.substring(0, end) + "...", size, bold, dots) > room) end--;
		String shorter = text.substring(0, end).stripTrailing() + "...";
		if (SHORTENED.size() > 500) SHORTENED.clear();
		SHORTENED.put(text, new Shortened(shorter, size, bold, room, dots, Modules.LOOK.font.get()));
		return shorter;
	}

	/** Texts that did not fit where they were last drawn, so that they are not measured letter by letter in every frame. */
	private static final Map<String, Shortened> SHORTENED = new HashMap<>();

	private record Shortened(String text, float size, boolean bold, float room, float dots, Look.Font font) {}

	// The big picture

	private Spot solid() {
		return spot(SOLID, 0, 0, 1, 1);
	}

	private Spot letter(Letters font, char letter, int size) {
		long key = key(font == Letters.BOLD ? BOLD : REGULAR, letter, size);
		Spot known = spots.get(key);
		if (known != null) return known;
		Letters.Picture picture = font.picture(letter, size);
		if (picture == null) {
			Spot nothing = new Spot(0, 0, 0, 0, 0, 0);
			spots.put(key, nothing);
			return nothing;
		}
		return keep(key, picture.dots(), picture.width(), picture.height(), picture.left(), picture.top());
	}

	private static long key(int kind, int which, int size) {
		return (long) kind << 56 | (long) which << 24 | size;
	}

	private Spot spot(int kind, int which, int size, int width, int height) {
		long key = key(kind, which, size);
		Spot known = spots.get(key);
		if (known != null) return known;
		return keep(key, make(kind, which, size, width, height), width, height, 0, 0);
	}

	private byte[] make(int kind, int which, int size, int width, int height) {
		byte[] result = new byte[width * height];
		switch (kind) {
			case SOLID -> Arrays.fill(result, (byte) -1);
			case ICON, QUIET -> {
				float scale = size / 24F;
				// A little wider in small sizes, where a line of one dot would look weak.
				float line = Math.max(1.75F, 1.35F / scale);
				for (Part part : icons.get(which)) {
					if (part.quiet != (kind == QUIET)) continue;
					byte[] more = part.filled ? part.outline.fill(width, height, scale) : part.outline.stroke(width, height, scale, line);
					for (int i = 0; i < result.length; i++) if ((more[i] & 255) > (result[i] & 255)) result[i] = more[i];
				}
			}
			default -> {
				for (int y = 0; y < height; y++) {
					for (int x = 0; x < width; x++) {
						double part;
						if (kind == GLOW) {
							double edge = width - 0.5;
							double out = Math.hypot(Math.max(0, edge - x), Math.max(0, edge - y)) - size;
							double t = Math.clamp((which - out) / (2.0 * which), 0, 1);
							part = t * t * (3 - 2 * t);
							part *= part;
						} else {
							double out = Math.hypot(size - x - 0.5, size - y - 0.5) - size;
							part = Math.clamp(0.5 - out, 0, 1);
							if (kind == RING) part = Math.min(part, Math.clamp(out + which + 0.5, 0, 1));
						}
						result[y * width + x] = (byte) Math.round(part * 255);
					}
				}
			}
		}
		return result;
	}

	/** Puts a shape into the big picture, row by row. If there is no room left, it stays away for one frame and a new picture is started. */
	private Spot keep(long key, byte[] shape, int width, int height, int left, int top) {
		int w = width + 2 * GAP, h = height + 2 * GAP;
		if (shelfX + w > PaintPage.SIDE) {
			shelfX = 0;
			shelfY += shelfHeight;
			shelfHeight = 0;
		}
		if (w > PaintPage.SIDE || shelfY + h > PaintPage.SIDE) {
			if (!full) PneumonoClient.LOGGER.debug("The picture with the menu's shapes is full, so it is started again");
			full = true;
			return new Spot(0, 0, 0, 0, left, top);
		}
		int[] pixels = new int[w * h];
		for (int y = 0; y < h; y++) {
			int from = Math.clamp(y - GAP, 0, height - 1) * width;
			for (int x = 0; x < w; x++) pixels[y * w + x] = (shape[from + Math.clamp(x - GAP, 0, width - 1)] & 255) << 24 | 0xFFFFFF;
		}
		page.write(pixels, shelfX, shelfY, w, h);
		Spot spot = new Spot(shelfX + GAP, shelfY + GAP, width, height, left, top);
		shelfX += w;
		shelfHeight = Math.max(shelfHeight, h);
		spots.put(key, spot);
		return spot;
	}

	// What goes to the graphics card

	private int dot(float units) {
		return Math.round(units * dots);
	}

	private void piece(Spot s, int x, int y, int width, int height, int top, int bottom) {
		// Its edge is never looked at, so that it can be stretched.
		if (s.width == 1 && s.height == 1) add(x, y, x + width, y + height, s.x + 0.5F, s.y + 0.5F, s.x + 0.5F, s.y + 0.5F, top, bottom);
		else add(x, y, x + width, y + height, s.x, s.y, s.x + s.width, s.y + s.height, top, bottom);
	}

	private void add(float x1, float y1, float x2, float y2, float u1, float v1, float u2, float v2, int top, int bottom) {
		if (x2 <= x1 || y2 <= y1 || u1 == u2 && u1 == 0) return;
		int at = count * 8;
		if (at + 8 > places.length) {
			places = Arrays.copyOf(places, places.length * 2);
			colors = Arrays.copyOf(colors, colors.length * 2);
		}
		places[at] = x1;
		places[at + 1] = y1;
		places[at + 2] = x2;
		places[at + 3] = y2;
		places[at + 4] = u1 / PaintPage.SIDE;
		places[at + 5] = v1 / PaintPage.SIDE;
		places[at + 6] = u2 / PaintPage.SIDE;
		places[at + 7] = v2 / PaintPage.SIDE;
		colors[count * 2] = faded(top);
		colors[count * 2 + 1] = faded(bottom);
		count++;
	}

	private int faded(int color) {
		float visible = alpha * screen;
		return visible == 1 ? color : Math.round((color >>> 24) * visible) << 24 | color & 0xFFFFFF;
	}

	/** Blends two colors, also how much they let through. */
	public static int mix(int a, int b, float t) {
		if (a == b || t <= 0) return a;
		if (t >= 1) return b;
		int result = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int from = a >>> shift & 255, to = b >>> shift & 255;
			result |= Math.round(from + (to - from) * t) << shift;
		}
		return result;
	}
}
