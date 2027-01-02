package dev.pneumono.client.visual;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.BlurPass;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.BlurMath;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;

/** Mixes each frame of the world with the ones before it. The HUD and menus are drawn later and stay sharp. */
public final class MotionBlur extends Module {
	public final Setting.Num strength = add(new Setting.Num("strength", "Strength (%)", 15, 5, 90, 5));

	private final BlurPass pass = new BlurPass();
	private long last;
	private int lastWidth;
	private int lastHeight;
	private long frames;

	public MotionBlur() {
		super("motion_blur", "Motion blur", "Smooths fast movement. Looks best at 60 FPS or more", Category.VISUAL, false);
	}

	/** Called after the world and hand are drawn. */
	public void render(int width, int height) {
		if (!on() || Game.screen() != null) {
			if (last != 0) {
				last = 0;
				pass.release();
			}
			return;
		}
		long now = System.nanoTime();
		boolean usable = last != 0 && width == lastWidth && height == lastHeight;
		float keep = usable ? BlurMath.keep(strength.get() / 100, (now - last) / 1e9) : 0;
		last = now;
		lastWidth = width;
		lastHeight = height;
		try {
			pass.draw(keep);
			frames++;
		} catch (RuntimeException e) {
			enabled.set(false);
			PneumonoClient.LOGGER.error("Motion blur failed and was switched off", e);
			Game.showMessage("Motion blur does not work with this graphics setup, so it was switched off.");
		}
	}

	/** Frames blurred so far. */
	public long frames() {
		return frames;
	}
}
