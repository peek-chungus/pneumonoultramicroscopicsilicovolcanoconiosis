package dev.pneumono.client.vulkan;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.Window;
import dev.pneumono.client.PneumonoClient;
import net.vulkanmod.config.video.VideoModeManager;
import net.vulkanmod.config.video.VideoModeSet;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

/**
 * Until the player chooses a resolution for fullscreen, the game keeps what the monitor is set to, as in the normal game. The same
 * goes for a monitor that doesn't have the chosen one. VulkanMod took the highest one that the first monitor knows, and saved it as if
 * the player had chosen it. That is wrong for many 4K monitors, for players with a stretched resolution or NVIDIA's DSR, and for a
 * second monitor.
 */
public final class FullscreenSize {
	private FullscreenSize() {
	}

	/** The resolution and refresh rate for the monitor that the game is on. */
	public static VideoModeSet.VideoMode of(VideoModeSet.VideoMode chosen) {
		if (PneumonoClient.BASELINE) return chosen;
		VideoModeSet size = VideoModeManager.getVideoModeSet(chosen);
		VideoModeSet.VideoMode now = VideoModeManager.getOsVideoMode();
		if (now == null || size != null && size.hasRefreshRate(chosen.refreshRate)) return chosen;
		// A copy, because the video settings change it
		return new VideoModeSet.VideoMode(now.width, now.height, now.bitDepth, now.refreshRate);
	}

	/**
	 * What the monitors are set to and where they are. The game only looks when it starts, and nothing tells it when the player changes
	 * that later. While the game is in fullscreen it may have changed one itself, so then the values from before are kept.
	 */
	public static void readMonitors(Window window) {
		if (GLFW.glfwGetWindowMonitor(window.handle()) != 0) return;
		for (Monitor monitor : VideoModeManager.monitors.values()) {
			GLFWVidMode now = GLFW.glfwGetVideoMode(monitor.getMonitor());
			if (now == null) continue;
			VideoModeManager.osVideoModes.put(monitor.getMonitor(), new VideoModeSet.VideoMode(now.width(), now.height(), now.redBits(), now.refreshRate()));
			monitor.refreshVideoModes();
		}
	}
}
