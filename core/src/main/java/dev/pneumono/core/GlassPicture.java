package dev.pneumono.core;

/**
 * A small picture of a menu over a land, for showing a look before it is picked. It does on the processor what glass.fsh does
 * on the graphics card, so the two must stay the same.
 */
public final class GlassPicture {
	/** @param pixels opacity, blue, green and red, as the graphics card wants it */
	public record Land(int[] pixels, int width, int height) {}

	/** The colors of a theme that show in it. */
	public record Colors(int accent, int panel, int text, boolean light) {
		public static Colors of(Theme theme) {
			return new Colors(theme.accent, theme.panel, theme.text, theme.light());
		}

		public static Colors of(Theme.Own own) {
			return new Colors(own.accent(), own.panel(), 0xFFF4F4F4, false);
		}
	}

	/** The menu in it is this many units high, so that its edges and shadow are large enough to see. */
	private static final float UNITS = 62;

	private static final float[] WEIGHTS = {0.2126F, 0.7152F, 0.0722F};

	private final int width;
	private final int height;
	private final float[] out;
	/** Dots for each unit. */
	private final float unit;

	private GlassPicture(int width, int height) {
		this.width = width;
		this.height = height;
		out = new float[width * height * 3];
		unit = height / UNITS;
	}

	/** @return the picture, each dot opacity, blue, green and red */
	public static int[] of(Land land, int width, int height, GlassLook look, Colors colors) {
		GlassPicture picture = new GlassPicture(width, height);
		picture.glass(land, look, colors);
		picture.menu(look, colors);
		int[] result = new int[width * height];
		for (int i = 0; i < result.length; i++) {
			result[i] = 0xFF000000 | Math.round(picture.out[i * 3 + 2]) << 16 | Math.round(picture.out[i * 3 + 1]) << 8 | Math.round(picture.out[i * 3]);
		}
		return result;
	}

	private void glass(Land land, GlassLook look, Colors colors) {
		int[] sharp = new int[width * height];
		// As much of the land as fits this shape, from its middle.
		float step = Math.min(land.width / (float) width, land.height / (float) height), left = (land.width - width * step) / 2, top = (land.height - height * step) / 2;
		for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) sharp[y * width + x] = land.pixels[(int) (top + (y + 0.5F) * step) * land.width + (int) (left + (x + 0.5F) * step)];
		int radius = (int) Math.round(look.blur() * height * 0.035);
		int[] soft = radius == 0 ? sharp : Blur.of(sharp, width, height, 1, radius, 0, 0);
		float w = width - 22 * unit, h = height - 15 * unit, cornerSize = (float) Math.min(7 * look.radius() * unit, h / 2);
		float[] d = new float[3];
		float dim = (float) look.dim(), dark = (float) look.darkness(), shine = (float) look.shine(), bend = (float) (look.bend() * GlassLook.EDGE * 0.6 * unit), edge = GlassLook.EDGE * 0.6F * unit;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				float px = x + 0.5F - width / 2F, py = y + 0.5F - height / 2F;
				distance(px, py, w, h, cornerSize, d);
				float away = d[0], nx = d[1], ny = d[2], inside = Math.clamp(0.5F - away, 0, 1);
				distance(px, py - GlassLook.FALL * 0.6F * unit, w, h, cornerSize, d);
				float far = 1 - Math.clamp(d[0] / (GlassLook.SHADOW * 0.5F * unit), 0, 1);
				float shade = (1 - dim) * (1 - (float) look.shadow() * GlassLook.DARKEST * far * far);
				float in = Math.clamp(1 + away / edge, 0, 1), pull = bend * (1 - (float) Math.sqrt(Math.max(0, 1 - in * in)));
				float rim = Math.clamp(1 + away / (1.1F * unit), 0, 1) * (0.1F + 0.75F * shine * Math.abs(nx * 0.45F + ny * 0.9F));
				float bright = 0;
				if (inside > 0) for (int c = 0; c < 3; c++) bright += WEIGHTS[c] * look(soft, x - nx * pull, y - ny * pull, 8 * c) / 255;
				for (int c = 0; c < 3; c++) {
					int shift = 8 * c, at = (y * width + x) * 3 + c;
					float around = (soft[y * width + x] >> shift & 255) * shade;
					float glass = inside == 0 ? 0 : look(soft, x - nx * pull, y - ny * pull, shift);
					glass += ((colors.light ? 255 : 0) - glass) * GlassLook.CALM * (colors.light ? 1 - bright : bright);
					glass += ((colors.panel >> 16 - shift & 255) - glass) * dark;
					glass += (255 - glass) * GlassLook.VEIL * shine;
					glass += ((colors.light ? 0 : 255) - glass) * rim;
					out[at] = around + (glass - around) * inside;
				}
			}
		}
	}

	private float look(int[] from, float x, float y, int shift) {
		x = Math.clamp(x, 0, width - 1.001F);
		y = Math.clamp(y, 0, height - 1.001F);
		int left = (int) x, top = (int) y, at = top * width + left;
		float across = x - left, down = y - top;
		float a = (from[at] >> shift & 255) * (1 - across) + (from[at + 1] >> shift & 255) * across;
		float b = (from[at + width] >> shift & 255) * (1 - across) + (from[at + width + 1] >> shift & 255) * across;
		return a + (b - a) * down;
	}

	/** How far a place is from the edge of a round rectangle around 0, less than 0 inside, and then in which direction that edge is. */
	private static void distance(float x, float y, float width, float height, float corner, float[] result) {
		float qx = Math.abs(x) - width / 2 + corner, qy = Math.abs(y) - height / 2 + corner;
		float nx, ny;
		if (qx > 0 && qy > 0) {
			float length = (float) Math.sqrt(qx * qx + qy * qy);
			nx = qx / length;
			ny = qy / length;
			result[0] = length - corner;
		} else {
			nx = qx > qy ? 1 : 0;
			ny = 1 - nx;
			result[0] = Math.max(qx, qy) - corner;
		}
		result[1] = x < 0 ? -nx : nx;
		result[2] = y < 0 ? -ny : ny;
	}

	/** A bar with pages, one of them open, and four tiles with switches. */
	private void menu(GlassLook look, Colors colors) {
		float left = 11 * unit, top = 7.5F * unit, w = width - 2 * left, h = height - 2 * top, side = w * 0.25F, r = (float) look.radius();
		int text = colors.text;
		for (int i = 0; i < 5; i++) {
			float y = top + h * (0.2F + 0.145F * i);
			if (i == 1) fill(left + side * 0.14F, y - 2.9F * unit, side * 0.78F, 5.8F * unit, 1.6F * unit * r, colors.accent, 1);
			fill(left + side * 0.26F, y - 0.8F * unit, side * (i % 2 == 0 ? 0.5F : 0.38F), 1.6F * unit, 0.8F * unit, i == 1 ? colors.panel : text, i == 1 ? 1 : 0.5F);
		}
		fill(left + side, top, Math.max(1, 0.35F * unit), h, 0, text, 0.12F);
		float from = left + side + 4 * unit, room = left + w - 4 * unit - from, gap = 2.5F * unit;
		fill(from, top + 5 * unit, room * 0.3F, 2 * unit, unit, text, 0.95F);
		float tile = (room - gap) / 2, first = top + 11 * unit, high = (top + h - 4 * unit - first - gap) / 2;
		for (int i = 0; i < 4; i++) {
			float x = from + (i % 2) * (tile + gap), y = first + i / 2 * (high + gap), on = i == 2 ? 0 : 1;
			fill(x, y, tile, high, 2.4F * unit * r, text, 0.09F);
			float wide = 7.4F * unit, tall = 4 * unit, switchX = x + tile - wide - 3 * unit, switchY = y + (high - tall) / 2, knob = tall - 1.4F * unit;
			fill(switchX, switchY, wide, tall, tall / 2, on == 1 ? colors.accent : text, on == 1 ? 1 : 0.25F);
			fill(switchX + 0.7F * unit + (wide - knob - 1.4F * unit) * on, switchY + 0.7F * unit, knob, knob, knob / 2, 0xFFFFFFFF, on == 1 ? 1 : 0.7F);
			fill(x + 3 * unit, y + high / 2 - 0.8F * unit, tile * 0.34F, 1.6F * unit, 0.8F * unit, text, 0.6F);
		}
	}

	private void fill(float x, float y, float w, float h, float corner, int color, float visible) {
		float[] d = new float[3];
		corner = Math.min(corner, Math.min(w, h) / 2);
		for (int row = Math.max(0, (int) y - 1); row < Math.min(height, y + h + 1); row++) {
			for (int column = Math.max(0, (int) x - 1); column < Math.min(width, x + w + 1); column++) {
				distance(column + 0.5F - x - w / 2, row + 0.5F - y - h / 2, w, h, corner, d);
				float part = Math.clamp(0.5F - d[0], 0, 1) * visible;
				if (part == 0) continue;
				for (int c = 0; c < 3; c++) {
					int at = (row * width + column) * 3 + c;
					out[at] += ((color >> 16 - 8 * c & 255) - out[at]) * part;
				}
			}
		}
	}
}
