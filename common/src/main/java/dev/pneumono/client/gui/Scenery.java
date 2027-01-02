package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.PaintPage;
import dev.pneumono.client.platform.Quads;
import dev.pneumono.core.Blur;
import dev.pneumono.core.GlassPicture;
import dev.pneumono.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;

/**
 * The land behind the title screen, and blurred behind every other menu. Each theme has it at another time of the day. It is read in
 * the background, goes to the graphics card in small pieces, and then it is only one picture in each frame. In a world it is thrown away.
 */
public final class Scenery {
	/** One for every screen, so that nothing jumps when moving between menus. */
	public static final Scenery SHARED = new Scenery();
	/** It is a little bigger than the window, so that it can move. */
	private static final float ZOOM = 1.06F;
	private static final int STRIPS = 16;
	private static final int SOFT_WIDTH = 320;
	/** Where the crater is in the picture, and how wide. */
	private static final float CRATER_X = 0.766F, CRATER_Y = 0.315F, CRATER = 0.034F;
	private static final int SPARKS = 22;
	/** The same in every theme, because it is lava. */
	private static final int HOT = 0xFFFFD36B, LAVA = 0xFFFF7A1E;
	private static final long SECOND = 1_000_000_000L;

	private record Made(Theme theme, boolean small, int width, int height, int[] sharp, int softHeight, int[] soft) {}

	private static final class Picture {
		private final Theme theme;
		private final boolean small;
		private final float shape;
		private final PaintPage sharp;
		private final PaintPage soft;
		private float visible;

		private Picture(Made made) {
			theme = made.theme;
			small = made.small;
			shape = made.width / (float) made.height;
			sharp = new PaintPage("pneumono:land", made.width, made.height);
			soft = new PaintPage("pneumono:land_blurred", SOFT_WIDTH, made.softHeight);
			soft.write(made.soft, 0, 0, SOFT_WIDTH, made.softHeight);
		}

		private void close() {
			sharp.close();
			soft.close();
		}
	}

	private record Trash(Picture picture, long since) {}

	private final long start = System.nanoTime();
	/** Written by the thread that makes it. */
	private volatile Made made;
	private volatile boolean making;
	private volatile boolean broken;
	private Picture picture;
	/** Under the new one until that is all there. */
	private Picture before;
	/** On its way to the graphics card. */
	private Picture next;
	private int strip;
	/** The game may still draw them in this frame. */
	private final ArrayDeque<Trash> trash = new ArrayDeque<>();
	private float soft;
	private long last;
	private float lookX;
	private float lookY;

	private Scenery() {}

	/** Starts to make the picture, so that it is there when the first menu comes up. */
	public void prepare() {
		if (made == null && !making && !broken && picture == null && next == null) make(Theme.current().land(), small());
	}

	private static boolean small() {
		var window = Minecraft.getInstance().getWindow();
		return window.getWidth() <= 1366 && window.getHeight() <= 800;
	}

	private void make(Theme theme, boolean small) {
		making = true;
		Util.backgroundExecutor().execute(() -> {
			try {
				made = read(theme, small);
			} catch (IOException | RuntimeException | LinkageError e) {
				broken = true;
				PneumonoClient.LOGGER.warn("The picture behind the menus can't be made, so they get a plain background", e);
			} finally {
				making = false;
			}
		});
	}

	private static Made read(Theme theme, boolean small) throws IOException {
		BufferedImage image = picture(theme);
		int width = image.getWidth(), height = image.getHeight();
		int[] sharp = colors(((DataBufferByte) image.getRaster().getDataBuffer()).getData(), width, height, small ? 2 : 1);
		if (small) {
			width /= 2;
			height /= 2;
		}
		int smaller = width / SOFT_WIDTH;
		return new Made(theme, small, width, height, sharp, height / smaller, Blur.of(sharp, width, height, smaller, 3, theme.panel, 0.45F));
	}

	/** Small enough for a card in the menu. May be called on any thread. */
	static GlassPicture.Land smallPicture(Theme theme) throws IOException {
		BufferedImage image = picture(theme);
		int smaller = Math.max(1, image.getWidth() / 640);
		return new GlassPicture.Land(colors(((DataBufferByte) image.getRaster().getDataBuffer()).getData(), image.getWidth(), image.getHeight(), smaller), image.getWidth() / smaller, image.getHeight() / smaller);
	}

	/** The game's own reader crashes the whole game with this kind of file. */
	private static BufferedImage picture(Theme theme) throws IOException {
		String name = theme.name().toLowerCase(Locale.ROOT);
		try (InputStream file = Scenery.class.getResourceAsStream("/assets/pneumono/land/" + name + ".jpg")) {
			if (file == null) throw new IOException("No picture for " + name);
			BufferedImage image = ImageIO.read(new MemoryCacheImageInputStream(file));
			if (image == null || image.getType() != BufferedImage.TYPE_3BYTE_BGR) throw new IOException("Not a picture in color: " + name);
			return image;
		}
	}

	/** Each result is opacity, blue, green and red, as the graphics card wants it, and the average of this many dots across and down. */
	private static int[] colors(byte[] bytes, int width, int height, int dots) {
		int w = width / dots, h = height / dots, half = dots * dots / 2;
		int[] result = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int blue = half, green = half, red = half;
				for (int row = 0; row < dots; row++) {
					for (int i = 0, at = ((y * dots + row) * width + x * dots) * 3; i < dots; i++, at += 3) {
						blue += bytes[at] & 255;
						green += bytes[at + 1] & 255;
						red += bytes[at + 2] & 255;
					}
				}
				result[y * w + x] = 0xFF000000 | blue / (dots * dots) << 16 | green / (dots * dots) << 8 | red / (dots * dots);
			}
		}
		return result;
	}

	/** Frees what it holds on the graphics card. Called while no menu shows it. */
	public void release() {
		made = null;
		if (picture == null && before == null && next == null && trash.isEmpty()) return;
		throwAway(picture);
		throwAway(before);
		throwAway(next);
		picture = before = next = null;
		soft = 0;
		empty(0);
	}

	private void throwAway(Picture old) {
		if (old != null) trash.add(new Trash(old, System.nanoTime()));
	}

	private void empty(long older) {
		long now = System.nanoTime();
		while (!trash.isEmpty() && now - trash.peek().since >= older) trash.poll().picture.close();
	}

	private void load() {
		empty(SECOND);
		Theme theme = Theme.current().land();
		boolean small = small();
		Made ready = made;
		if (ready != null) {
			if (next == null) {
				next = new Picture(ready);
				strip = 0;
			}
			// All of it at once would take longer than a frame.
			int from = ready.height * strip / STRIPS, to = ready.height * ++strip / STRIPS;
			next.sharp.write(Arrays.copyOfRange(ready.sharp, from * ready.width, to * ready.width), 0, from, ready.width, to - from);
			if (strip < STRIPS) return;
			made = null;
			throwAway(before);
			before = picture;
			picture = next;
			next = null;
		} else if (!making && !broken && (picture == null || picture.theme != theme || picture.small && !small)) {
			make(theme, small);
		}
	}

	/** Paints over the whole window. In other menus it is blurred and darker, and gets there softly after the title screen. */
	public void draw(Draw draw, boolean blurred) {
		load();
		long now = System.nanoTime();
		float seconds = Math.min(0.1F, (now - last) / (float) SECOND);
		boolean jump = now - last > SECOND / 2 || !Modules.LOOK.animated.get();
		last = now;
		float step = jump ? 1 : 1 - (float) Math.exp(-seconds / 0.07F);
		soft += ((blurred ? 1 : 0) - soft) * step;
		if (Math.abs((blurred ? 1 : 0) - soft) < 0.004F) soft = blurred ? 1 : 0;

		Theme theme = Theme.current();
		float width = draw.screenWidth(), height = draw.screenHeight();
		if (picture == null || picture.visible < 1 && before == null) {
			Paint paint = Paint.on(draw);
			paint.rect(0, 0, width, height, theme.skyTop, Theme.mix(theme.ground, theme.horizon, 0.25));
			paint.done();
		}
		if (picture == null) return;
		boolean moving = Modules.LOOK.moving.get();
		look(moving, seconds);
		if (picture.visible < 1) picture.visible = jump && before == null ? 1 : Math.min(1, picture.visible + seconds / 0.35F);
		if (before != null) {
			show(draw, before, width, height, 1);
			if (picture.visible == 1) {
				throwAway(before);
				before = null;
			}
		}
		show(draw, picture, width, height, picture.visible);
		if (soft < 1) lights(draw, width, height, moving);
	}

	/** The same for the game's own menus, which write in white on it. */
	public void drawDark(Draw draw) {
		draw(draw, true);
		if (!Theme.current().light()) return;
		Paint paint = Paint.on(draw);
		paint.rect(0, 0, draw.screenWidth(), draw.screenHeight(), 0xA0182028);
		paint.done();
	}

	/** It follows the mouse a little, as if it was far away. */
	private void look(boolean moving, float seconds) {
		if (!moving) {
			lookX = lookY = 0;
			return;
		}
		Minecraft game = Minecraft.getInstance();
		var window = game.getWindow();
		float x = Math.clamp((float) game.mouseHandler.getScaledXPos(window) / window.getGuiScaledWidth() * 2 - 1, -1, 1);
		float y = Math.clamp((float) game.mouseHandler.getScaledYPos(window) / window.getGuiScaledHeight() * 2 - 1, -1, 1);
		float step = 1 - (float) Math.exp(-seconds / 0.35F);
		lookX += (x - lookX) * step;
		lookY += (y - lookY) * step;
	}

	/** How much of its width shows. */
	private static float across(Picture picture, float width, float height) {
		return Math.min(1, width / height / picture.shape) / ZOOM;
	}

	private static float down(Picture picture, float width, float height) {
		return Math.min(1, picture.shape / (width / height)) / ZOOM;
	}

	/** Where its left end is. In a narrow window the volcano stays in view. */
	private float left(float across) {
		float free = 1 - across, middle = Math.clamp(CRATER_X - 0.72F * across, 0, free);
		float room = (1 - 1 / ZOOM) / 2;
		return Math.clamp(middle + lookX * room * 0.7F, 0, free);
	}

	private float top(float down) {
		return (1 - down) / 2 * (1 + lookY * 0.7F);
	}

	private void show(Draw draw, Picture picture, float width, float height, float visible) {
		float across = across(picture, width, height), down = down(picture, width, height), left = left(across), top = top(down);
		float[] places = {0, 0, width, height, left, top, left + across, top + down};
		if (soft < 1) quad(draw, picture.sharp, places, visible);
		if (soft > 0) quad(draw, picture.soft, places, visible * soft);
	}

	/** A part of the menu that shows the land as it is, without blur. Until that is there it has the colors of the sky. */
	void window(Draw draw, float x, float y, float width, float height) {
		load();
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		paint.rect(x, y, width, height, theme.skyTop, Theme.mix(theme.ground, theme.horizon, 0.25));
		paint.done();
		if (picture == null) return;
		float across = Math.min(1, width / height / picture.shape), down = Math.min(1, picture.shape / (width / height));
		float left = (1 - across) / 2, top = (1 - down) / 2;
		quad(draw, picture.sharp, new float[] {x, y, x + width, y + height, left, top, left + across, top + down}, 1);
	}

	private static void quad(Draw draw, PaintPage page, float[] places, float visible) {
		int color = Theme.alpha(0xFFFFFF, Math.round(255 * visible));
		draw.quads(new Quads(page, places, new int[] {color, color}), 1);
	}

	/** The lava breathes, and small square sparks fly out of the crater, like those of the game's own lava. */
	private void lights(Draw draw, float width, float height, boolean moving) {
		Theme theme = Theme.current();
		float across = across(picture, width, height), down = down(picture, width, height);
		float x = (CRATER_X - left(across)) / across * width, y = (CRATER_Y - top(down)) / down * height, half = CRATER / 2 / across * width;
		double time = moving ? (System.nanoTime() - start) / 1e9 : 30;
		Paint paint = Paint.on(draw).fade(picture.visible * (1 - soft));
		float breath = (float) (Math.sin(time * 0.9) * 0.6 + Math.sin(time * 2.3 + 1) * 0.4);
		paint.glow(x - half, y - half * 0.3F, half * 2, half * 0.6F, half * 0.3F, half * 4, Theme.alpha(LAVA, Math.round(34 + 24 * breath)));
		for (int i = 0; i < SPARKS; i++) {
			double lasts = 3 + 4 * hash(i, 1), age = (time / lasts + hash(i, 2)) % 1;
			long turn = (long) (time / lasts + hash(i, 2));
			double side = hash(i, 3 + turn) * 2 - 1, high = 0.4 + hash(i, 7 + turn);
			// Up and down again, as if it was thrown.
			float at = (float) (x + half * (side * 0.7 + age * side * 4)), up = (float) (y - height * 0.13 * high * (3.4 * age - 3.0 * age * age));
			float size = height * (0.0032F + 0.0022F * (float) hash(i, 11)) * (float) (1 - 0.7 * age);
			paint.rect(at - size / 2, up - size / 2, size, size, Theme.alpha(Theme.mix(HOT, LAVA, age), (int) (255 * Math.min(1, (1 - age) * 4))));
		}
		paint.done();
	}

	private static double hash(long a, long b) {
		long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
		h = (h ^ h >>> 29) * 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		return (h & 0xFFFFFF) / (double) 0x1000000;
	}

	/** Whether there is a picture to look at. For tests. */
	public boolean ready() {
		return broken || picture != null && picture.visible == 1 && picture.theme == Theme.current().land() && before == null;
	}
}
