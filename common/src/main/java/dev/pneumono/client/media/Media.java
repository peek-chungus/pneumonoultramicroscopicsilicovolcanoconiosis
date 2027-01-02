package dev.pneumono.client.media;

import dev.pneumono.client.BackgroundJobs;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.media.MediaSource.Press;
import org.lwjgl.system.Platform;

import java.io.IOException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Keeps an eye on what the PC plays while the media player is on, on a thread of its own, because Windows can take its time. */
public final class Media {
	/** In milliseconds. After a click the answer should show soon. */
	private static final int USUALLY = 1000, AFTER_CLICK = 250, AFTER_PROBLEMS = 10_000;
	/** Looks that came out empty until we believe it. Between two songs there is often nothing for a moment. */
	private static final int EMPTY = 2, PROBLEMS = 3;

	/** Only tests change this. Null where nobody can say what is playing. */
	public static Callable<MediaSource> source = Platform.get() == Platform.WINDOWS ? WindowsMedia::new : null;

	private static final BlockingQueue<Press> PRESSED = new LinkedBlockingQueue<>(8);
	private static volatile boolean wanted;
	private static volatile Song song;
	/** Render thread only. */
	private static Thread thread;

	private Media() {}

	/** What plays right now, or null. */
	public static Song song() {
		return song;
	}

	public static boolean possible() {
		return source != null;
	}

	/** Does nothing while the media player is off. */
	public static void press(Press button) {
		if (wanted) PRESSED.offer(button);
	}

	public static void tick() {
		wanted = Modules.MEDIA_PLAYER.on() && possible();
		if (!wanted || thread != null && thread.isAlive()) return;
		PRESSED.clear();
		thread = BackgroundJobs.start("media player", Media::watch);
	}

	private static void watch() {
		int empty = 0, problems = 0, soon = 0;
		try (MediaSource from = source.call()) {
			while (wanted) {
				Press press = PRESSED.poll(problems >= PROBLEMS ? AFTER_PROBLEMS : soon > 0 ? AFTER_CLICK : USUALLY, TimeUnit.MILLISECONDS);
				if (!wanted) break;
				try {
					if (press != null) {
						from.press(press);
						soon = 4;
						continue;
					}
					soon--;
					Song now = from.read();
					problems = 0;
					empty = now == null ? empty + 1 : 0;
					if (now != null || empty >= EMPTY) song = now;
				} catch (IOException e) {
					// It happens when the other program closes just then.
					if (++problems != PROBLEMS) continue;
					PneumonoClient.LOGGER.warn("Can't find out what is playing: {}", e.getMessage());
					song = null;
				}
			}
		} catch (Exception | LinkageError e) {
			PneumonoClient.LOGGER.warn("The media player does not work here", e);
			// Not again and again. Switching it on once more after a restart tries again.
			source = null;
		} finally {
			song = null;
		}
	}
}
