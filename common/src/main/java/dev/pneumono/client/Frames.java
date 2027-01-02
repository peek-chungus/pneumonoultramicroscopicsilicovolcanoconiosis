package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import dev.pneumono.client.shots.PictureReader;
import dev.pneumono.core.Calm;
import dev.pneumono.core.RecentLow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;

/** Times every rendered frame. */
public final class Frames {
	public static final RecentLow LOW = new RecentLow();
	/** Two ticks. After a frame that takes longer than this, the game has ticks to catch up on. */
	private static final Calm CALM = new Calm(100_000_000, 1_000_000_000);
	private static long last;
	private static long length;
	private static boolean playing;

	private Frames() {}

	public static void onFrame() {
		long now = System.nanoTime();
		if (last != 0) length = now - last;
		CALM.frame(now);
		TickCache.frame(now);
		PictureReader.frame();
		Modules.SCREENSHOTS.frame();
		boolean before = playing;
		playing = playing();
		if (!playing) LOW.clear();
		else if (before) LOW.record(now, length);
		if (last != 0) Benchmark.onFrame(now, length);
		last = now;
	}

	/** The long frames of a loading screen, or of a window in the background with its lower FPS limit, say nothing about playing. */
	private static boolean playing() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && minecraft.isWindowActive() && !Game.loading() && !(Game.screen() instanceof LevelLoadingScreen);
	}

	/** Whether this is a good moment for work that can wait: the game has run smoothly for a second. */
	public static boolean calm() {
		return CALM.at(System.nanoTime());
	}

	/** How long the last frame took, with all waiting. */
	public static long length() {
		return length;
	}
}
