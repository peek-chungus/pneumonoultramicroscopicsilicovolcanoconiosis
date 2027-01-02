package dev.pneumono.client;

import dev.pneumono.core.Smooth;
import dev.pneumono.client.platform.Game;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

import java.util.Locale;

public final class ZoomState {
	private static final Smooth SMOOTH = new Smooth(1);
	private static final double MAX = 50;
	private static double scrolled = 1;
	private static float lastFov;
	private static boolean wasDown;
	private static boolean taken;

	private ZoomState() {}

	public static boolean held() {
		boolean down = Modules.ZOOM.on() && PneumonoClient.ZOOM_KEY.isDown() && Game.screen() == null;
		// Looked up once for each press, not for each frame, because it goes through all keys.
		if (down && !wasDown) taken = takenBy() != null;
		wasDown = down;
		return down && !taken;
	}

	/**
	 * What has the key instead of this zoom, or null. Zoomify, OK Zoomer, Logical Zoom and Essential all start out on C, which
	 * many pick for this one too, and both zooms at once would multiply. The player added that mod to zoom with it, so this one steps back.
	 */
	public static KeyMapping takenBy() {
		for (KeyMapping other : Minecraft.getInstance().options.keyMappings) {
			if (other != PneumonoClient.ZOOM_KEY && zooms(other) && PneumonoClient.ZOOM_KEY.same(other)) return other;
		}
		return null;
	}

	/** Whether this is the zoom of another mod. */
	private static boolean zooms(KeyMapping other) {
		return other.getName().toLowerCase(Locale.ROOT).endsWith("zoom");
	}

	/** Whether the player is zooming with the key that this other action is on as well. */
	public static boolean uses(KeyMapping other) {
		return held() && PneumonoClient.ZOOM_KEY.same(other);
	}

	/**
	 * A number pressed while zooming picks that slot and nothing else. A creative player who wanted to save the hotbar has to
	 * hear that, because loading one that was never saved empties the hotbar.
	 */
	public static void slotPicked(Minecraft minecraft) {
		boolean saves = uses(minecraft.options.keySaveHotbarActivator);
		if (!minecraft.player.hasInfiniteMaterials() || !saves && !uses(minecraft.options.keyLoadHotbarActivator)) return;
		Game.showStatus("Hotbar not " + (saves ? "saved" : "loaded") + ": " + PneumonoClient.ZOOM_KEY.getTranslatedKeyMessage().getString() + " also zooms. You can change that in Controls");
	}

	/** Called once per frame by the camera. */
	public static float apply(float fov) {
		boolean held = held();
		if (!held) scrolled = 1;
		double target = held ? Math.clamp(Modules.ZOOM.factor.get() * scrolled, 1.0, MAX) : 1;
		lastFov = (float) (fov / SMOOTH.update(target, Modules.ZOOM.smooth.get(), System.nanoTime()));
		return lastFov;
	}

	public static float lastFov() {
		return lastFov;
	}

	/**
	 * Takes a turn of the wheel while zooming, and says whether it did. Reads it the way the hotbar does: with the game's two
	 * scroll options, with touchpads that send many small steps, and sideways, which is what Shift does to the wheel on a Mac.
	 */
	public static boolean scroll(double x, double y) {
		double amount = y == 0 ? -x : y;
		if (!held() || !Modules.ZOOM.scroll.get() || amount == 0) return false;
		Options options = Minecraft.getInstance().options;
		double notches = (options.discreteMouseScroll().get() ? Math.signum(amount) : amount) * options.mouseWheelSensitivity().get();
		// Stops where the zoom stops, so that scrolling back works right away.
		double factor = Modules.ZOOM.factor.get();
		scrolled = Math.clamp(scrolled * Math.pow(1.15, notches), 1 / factor, MAX / factor);
		return true;
	}

	/** Slows the mouse to match the zoom. */
	public static double turnScale() {
		return 1 / SMOOTH.value();
	}
}
