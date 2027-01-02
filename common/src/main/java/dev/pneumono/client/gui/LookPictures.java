package dev.pneumono.client.gui;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.PaintPage;
import dev.pneumono.client.platform.Quads;
import dev.pneumono.core.GlassLook;
import dev.pneumono.core.GlassPicture;
import dev.pneumono.core.Theme;
import net.minecraft.util.Util;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/** The small pictures on the page Themes. They are made in the background, each time something on them changes. */
final class LookPictures {
	/** The most that are on the screen at a time. */
	static final int SLOTS = 6;
	private static final int WIDTH = 640, HEIGHT = 320;

	/** Everything a picture depends on. The corner is round at the top only, where the card is. */
	private record Wanted(Object card, Theme land, GlassLook look, GlassPicture.Colors colors, int width, int height, int corner) {}

	private record Made(Wanted wanted, int[] pixels) {}

	private static final class Slot {
		PaintPage page;
		Wanted shown;
		/** Written by the thread that makes it. */
		volatile Made made;
		volatile boolean making;
	}

	private final Slot[] slots = new Slot[SLOTS];
	/** Read only once for each theme. Used by the threads that make the pictures. */
	private final Map<Theme, GlassPicture.Land> lands = new EnumMap<>(Theme.class);

	LookPictures() {
		for (int i = 0; i < SLOTS; i++) slots[i] = new Slot();
	}

	/** Shows it, or nothing for the few frames until it is there. */
	void draw(Draw draw, int number, Object card, Theme land, GlassLook look, GlassPicture.Colors colors, float x, float y, float width, float height, float corner, float visible) {
		float dots = draw.dots();
		int left = Math.round(x * dots), top = Math.round(y * dots), w = Math.min(WIDTH, Math.round((x + width) * dots) - left), h = Math.min(HEIGHT, Math.round((y + height) * dots) - top);
		if (w < 8 || h < 8) return;
		Slot slot = slots[number];
		Wanted wanted = new Wanted(card, land.land(), look, colors, w, h, Math.round(corner * dots));
		Made made = slot.made;
		if (made != null) {
			slot.made = null;
			if (slot.page == null) slot.page = new PaintPage("pneumono:look_" + number, WIDTH, HEIGHT);
			slot.page.write(made.pixels, 0, 0, made.wanted.width, made.wanted.height);
			slot.shown = made.wanted;
		}
		if (!wanted.equals(slot.shown) && !slot.making) make(slot, wanted);
		// What another card had in this place says nothing about this one.
		if (slot.shown == null || !slot.shown.card.equals(card)) return;
		int color = Theme.alpha(0xFFFFFF, Math.round(255 * visible));
		float[] places = {left, top, left + Math.round(width * dots), top + Math.round(height * dots), 0, 0, slot.shown.width / (float) WIDTH, slot.shown.height / (float) HEIGHT};
		draw.quads(new Quads(slot.page, places, new int[] {color, color}), 1 / dots);
	}

	private void make(Slot slot, Wanted wanted) {
		slot.making = true;
		Util.backgroundExecutor().execute(() -> {
			try {
				int[] pixels = GlassPicture.of(land(wanted.land), wanted.width, wanted.height, wanted.look, wanted.colors);
				cutCorners(pixels, wanted.width, wanted.height, wanted.corner);
				slot.made = new Made(wanted, pixels);
			} catch (IOException | RuntimeException e) {
				PneumonoClient.LOGGER.warn("A picture of a look can't be made", e);
				slot.made = new Made(wanted, new int[wanted.width * wanted.height]);
			} finally {
				slot.making = false;
			}
		});
	}

	private GlassPicture.Land land(Theme theme) throws IOException {
		synchronized (lands) {
			GlassPicture.Land land = lands.get(theme);
			if (land == null) lands.put(theme, land = Scenery.smallPicture(theme));
			return land;
		}
	}

	private static void cutCorners(int[] pixels, int width, int height, int corner) {
		int r = Math.min(corner, Math.min(width / 2, height));
		for (int y = 0; y < r; y++) {
			for (int x = 0; x < r; x++) {
				double part = Math.clamp(r - Math.hypot(r - x - 0.5, r - y - 0.5) + 0.5, 0, 1);
				if (part == 1) continue;
				for (int at : new int[] {y * width + x, y * width + width - 1 - x}) pixels[at] = (int) Math.round(255 * part) << 24 | pixels[at] & 0xFFFFFF;
			}
		}
	}

	/** Whether all that were asked for are there. For tests. */
	boolean ready() {
		for (Slot slot : slots) if (slot.making || slot.made != null) return false;
		return true;
	}
}
