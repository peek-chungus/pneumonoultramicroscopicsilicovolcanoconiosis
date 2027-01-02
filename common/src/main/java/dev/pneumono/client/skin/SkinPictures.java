package dev.pneumono.client.skin;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.PaintPage;
import dev.pneumono.client.platform.Quads;
import dev.pneumono.core.skin.SkinDrawing;
import dev.pneumono.core.skin.SkinImage;
import dev.pneumono.core.skin.SkinShelf;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.util.HashMap;
import java.util.Map;

/** Small pictures of characters for the collection, each made once in the background for the size that it is shown in. Render thread only. */
public final class SkinPictures {
	/** The graphics card may still draw one that was shown just now. */
	private static final long KEPT = 4_000_000_000L;
	/** No frame should get long because many are ready at the same time. */
	private static final int AT_ONCE = 4;

	private record Which(SkinImage image, boolean slim, int width, int height) {}

	private static final class Picture {
		private int[] dots;
		private PaintPage page;
		private Quads quads;
		private int left, top;
		private long asked;
	}

	private static final Map<Which, Picture> PICTURES = new HashMap<>();
	private static int written;

	private SkinPictures() {}

	/** Returns whether it is ready. */
	public static boolean draw(Draw draw, SkinShelf.Skin skin, float x, float y, float width, float height) {
		float dots = draw.dots();
		Which which = new Which(skin.image(), skin.slim(), Math.max(1, Math.round(width * dots)), Math.max(1, Math.round(height * dots)));
		Picture picture = PICTURES.get(which);
		if (picture == null) {
			PICTURES.put(which, picture = new Picture());
			Picture made = picture;
			Util.backgroundExecutor().execute(() -> {
				int[] result = SkinDrawing.draw(which.image, which.slim, which.width, which.height);
				Minecraft.getInstance().execute(() -> made.dots = result);
			});
		}
		picture.asked = System.nanoTime();
		if (picture.page == null) {
			if (picture.dots == null || written >= AT_ONCE) return false;
			written++;
			picture.page = new PaintPage("pneumono:skin", which.width, which.height);
			picture.page.write(picture.dots, 0, 0, which.width, which.height);
			picture.dots = null;
		}
		int left = Math.round(x * dots), top = Math.round(y * dots);
		if (picture.quads == null || picture.left != left || picture.top != top) {
			picture.left = left;
			picture.top = top;
			picture.quads = new Quads(picture.page, new float[] {left, top, left + which.width, top + which.height, 0, 0, 1, 1}, new int[] {-1, -1});
		}
		draw.quads(picture.quads, 1 / dots);
		return true;
	}

	/** Once per frame that shows some. */
	public static void frame() {
		written = 0;
	}

	/** Once per game tick. */
	public static void tick() {
		if (PICTURES.isEmpty()) return;
		long now = System.nanoTime();
		PICTURES.values().removeIf(picture -> {
			if (now - picture.asked < KEPT) return false;
			if (picture.page != null) picture.page.close();
			return true;
		});
	}
}
