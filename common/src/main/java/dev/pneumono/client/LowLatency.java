package dev.pneumono.client;

import dev.pneumono.client.platform.FrameQueue;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.platform.NewestMouse;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;

/**
 * Turns the camera with the newest mouse movement. Minecraft reads the mouse, then may wait for the graphics card or run a
 * tick, and only then draws. This reads it once more after that wait, see {@link NewestMouse}. Keys and clicks come when they always do.
 */
public final class LowLatency extends Module {
	LowLatency() {
		super("low_latency", "Less input delay", "Reads the mouse right before drawing" + (FrameQueue.BY_DEFAULT ? " and keeps fewer finished frames waiting" : ""), Category.PERFORMANCE, true);
		if (FrameQueue.AVAILABLE) add(FrameQueue.SETTING);
	}

	/** How many frames may wait depends on the graphics card. */
	@Override
	protected boolean shared(Setting<?> setting) {
		return setting != FrameQueue.SETTING;
	}

	/** Only while playing: a menu may close or open another one when it gets input, and that is not safe halfway a frame. */
	public boolean shouldReadMouse() {
		Minecraft minecraft = Minecraft.getInstance();
		return on() && minecraft.level != null && minecraft.player != null && Game.screen() == null && minecraft.mouseHandler.isMouseGrabbed();
	}
}
