package dev.pneumono.client.gui;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.PaintPage;
import dev.pneumono.client.platform.Quads;
import dev.pneumono.core.ShrinkClear;
import dev.pneumono.core.Theme;
import net.minecraft.util.Util;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * The client's logo, an M with a diamond above it. It keeps its colors in every theme. Where it is large, it is made of cracked lava.
 * That is a picture, which is made smaller once for the size it has on this monitor. Everywhere else it is flat, from icons.txt.
 */
final class Logo {
	private static final int WHITE = 0xFFFFFFFF, DARK = 0xFF241B20, ORANGE = 0xFFFF5A1F;
	/** In dots. With fewer, the cracks run into each other. */
	private static final int SMALLEST_LAVA = 120;
	/** Where the M with its diamond is in the picture, as parts of the picture's width. Around it is the glow. */
	private static final float LEFT = 52.5F / 880, TOP = 52 / 880F, WIDTH = 775 / 880F, HEIGHT = 708 / 880F;

	private record Made(int size, int width, int height, int[] colors) {}

	/** Written by the thread that makes it. */
	private static volatile Made made;
	private static volatile boolean making;
	private static volatile boolean broken;
	private static PaintPage page;
	/** The one before. The game may still draw it in this frame. */
	private static PaintPage retired;
	private static int size;
	private static int width;
	private static int height;

	private Logo() {}

	/** The flat one, in a square with sides of this size, which it fills. */
	static void draw(Paint paint, float x, float y, float size, boolean onBright) {
		// The lines in icons.txt keep 1.5 of 24 free on each side.
		float field = size * 24 / 21, edge = field * 1.5F / 24;
		paint.icon("logo", x - edge, y - edge, field, onBright ? DARK : WHITE, ORANGE);
	}

	/** Whether there are enough dots for the lava. */
	static boolean lava(Draw draw, float size) {
		return !broken && size * draw.dots() >= SMALLEST_LAVA;
	}

	/** The one of lava, as wide as this, with its middle at this height. It shows a few frames later the first time. */
	static void drawLava(Draw draw, float x, float middle, float size) {
		float dots = draw.dots();
		load(Math.round(size * dots / WIDTH));
		if (page == null) return;
		// While the window changes its size, the old one gets stretched.
		float wide = Math.round(size * dots / WIDTH), high = wide * height / width;
		float left = Math.round(x * dots - LEFT * wide), top = Math.round(middle * dots - (TOP + HEIGHT / 2) * wide);
		int color = Theme.alpha(0xFFFFFF, Math.round(255 * Paint.screenFade()));
		draw.quads(new Quads(page, new float[] {left, top, left + wide, top + high, 0, 0, 1, 1}, new int[] {color, color}), 1 / dots);
	}

	private static void load(int wanted) {
		Made ready = made;
		if (ready != null) {
			made = null;
			if (retired != null) retired.close();
			retired = page;
			size = ready.size;
			width = ready.width;
			height = ready.height;
			page = new PaintPage("pneumono:logo", width, height);
			page.write(ready.colors, 0, 0, width, height);
		} else if (size != wanted && !making && !broken) {
			making = true;
			Util.backgroundExecutor().execute(() -> {
				try {
					made = read(wanted);
				} catch (IOException | RuntimeException | LinkageError e) {
					broken = true;
					PneumonoClient.LOGGER.warn("The picture of the logo can't be made, so the flat one is shown", e);
				} finally {
					making = false;
				}
			});
		}
	}

	private static Made read(int wanted) throws IOException {
		try (InputStream file = Logo.class.getResourceAsStream("/assets/pneumono/logo.png")) {
			BufferedImage image = file == null ? null : ImageIO.read(new MemoryCacheImageInputStream(file));
			if (image == null) throw new IOException("No picture of the logo");
			int w = image.getWidth(), h = image.getHeight();
			int width = Math.min(wanted, w), height = Math.max(1, Math.round(h * width / (float) w));
			int[] colors = ShrinkClear.to(image.getRGB(0, 0, w, h, null, 0, w), w, h, width, height);
			// The graphics card wants opacity, blue, green and red.
			for (int i = 0; i < colors.length; i++) colors[i] = colors[i] & 0xFF00FF00 | colors[i] >> 16 & 255 | (colors[i] & 255) << 16;
			return new Made(wanted, width, height, colors);
		}
	}

	/** Whether it is there in the size it was last asked for. For tests. */
	static boolean ready() {
		return broken || page != null && !making && made == null;
	}
}
