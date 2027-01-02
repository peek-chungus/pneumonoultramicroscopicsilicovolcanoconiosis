package dev.pneumono.client.platform;

import dev.pneumono.client.mixin.RenderSystemAccessor;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Reads the mouse once more halfway a frame, and nothing but the mouse. The system hands over all input at once, so keys, clicks, files
 * and a new window size wait here until the game asks for input itself, right after the picture is done. The game isn't made for them
 * any earlier: F2 saved a picture with nothing but sky, because VulkanMod had only just begun it.
 */
public final class NewestMouse {
	private static final Queue<Runnable> LATER = new ArrayDeque<>();
	private static boolean reading;
	private static boolean catchingUp;
	private static long lastRead;

	private NewestMouse() {}

	public static void read() {
		reading = true;
		try {
			RenderSystemAccessor.pneumono$pollEvents();
		} finally {
			reading = false;
		}
	}

	/** The system has just handed over all input. */
	public static void wasRead() {
		lastRead = System.nanoTime();
	}

	/** Whether that is less than so many nanoseconds ago. Asking the system takes a while, so nobody has to do it again then. */
	public static boolean isFresh(long age) {
		return System.nanoTime() - lastRead < age;
	}

	/** All input that is no mouse movement comes through here, in the order in which it happened. */
	public static void handle(Runnable input) {
		if (reading) {
			LATER.add(input);
		} else {
			catchUp();
			input.run();
		}
	}

	/** The game asks for input: first comes what arrived while the mouse was read. */
	public static void catchUp() {
		if (reading || catchingUp) return;
		catchingUp = true;
		try {
			for (Runnable input; (input = LATER.poll()) != null; ) input.run();
		} finally {
			catchingUp = false;
		}
	}
}
