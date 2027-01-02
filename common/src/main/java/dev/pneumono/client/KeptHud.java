package dev.pneumono.client;

/**
 * Working out the HUD is about a tenth of the work for a frame. At many hundred frames per second nobody sees whether it was
 * new in each of them, so the last one is drawn again until it is about 4 ms old or a game tick has passed. Below about
 * 375 frames per second every frame still gets its own. Render thread only.
 */
public final class KeptHud {
	public static final long NANOS = 4_000_000;
	/** Only the test changes this, because a slow computer never has frames that short. */
	public static long nanos = NANOS;
	/** How many frames showed the last HUD again so far. Only the test reads it. */
	public static int repeated;

	/** Popups of another mod are there that it has to draw in every frame, see {@code WalksyPopupsMixin}. */
	public static boolean popups;

	/** What the HUD's renderer does with the HUD of this frame. */
	public enum Step {NORMAL, KEEP, AGAIN}

	/** The part of the game that draws the HUD. It still has what it drew last. */
	public interface Drawer {
		/** Whether the last HUD is still there with all its pictures. */
		boolean pneumono$usable();
	}

	/** When a HUD was worked out, and for which window. */
	private static final class Made {
		private long time;
		private int tick, width, height, scale;
	}

	private static Made shown = new Made(), next = new Made();
	private static Step step = Step.NORMAL;
	private static Drawer drawer;
	private static long lastFrame;

	private KeptHud() {}

	/** Whether the feature is on. The HUD of other mods can stick to things in the world, and has to follow the eyes in every frame. */
	public static boolean on() {
		return !PneumonoClient.BASELINE && Modules.FAST_DRAWING.on() && !OtherHuds.found();
	}

	/**
	 * Called in every frame before the HUD is worked out.
	 *
	 * @param plain whether there is only the HUD, and no menu or loading screen
	 * @return whether to show the last HUD again and not work out a new one
	 */
	public static boolean start(Drawer drawer, boolean plain, int width, int height, int scale) {
		long now = System.nanoTime(), frame = now - lastFrame;
		lastFrame = now;
		KeptHud.drawer = drawer;
		if (!plain || popups || !on()) {
			step = Step.NORMAL;
			return false;
		}
		boolean again = now - shown.time + frame / 2 < nanos && shown.tick == TickCache.tick
				&& shown.width == width && shown.height == height && shown.scale == scale && drawer.pneumono$usable();
		step = again ? Step.AGAIN : Step.KEEP;
		if (again) {
			repeated++;
		} else {
			next.time = now;
			next.tick = TickCache.tick;
			next.width = width;
			next.height = height;
			next.scale = scale;
		}
		return again;
	}

	/** Whether this frame shows the last HUD again. */
	public static boolean again() {
		return step == Step.AGAIN;
	}

	/** What to do in the one drawing that belongs to the HUD of this frame. Everything else is left alone. */
	public static Step take(Drawer asking) {
		if (asking != drawer) return Step.NORMAL;
		Step taken = step;
		step = Step.NORMAL;
		return taken;
	}

	/** The new HUD is drawn, and its renderer keeps it. */
	public static void kept() {
		Made last = shown;
		shown = next;
		next = last;
	}
}
