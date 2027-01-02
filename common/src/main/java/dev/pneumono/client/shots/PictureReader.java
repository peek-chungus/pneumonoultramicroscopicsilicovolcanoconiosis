package dev.pneumono.client.shots;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.ScreenCopy;
import net.minecraft.util.Util;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Reads the picture for a screenshot while the game goes on. The game reads it pixel by pixel between two frames. With VulkanMod it
 * also waits for the graphics card before that, and the memory it reads from is one that is very slow for the processor to read, so
 * a large window stood still for a fifth of a second.
 */
public final class PictureReader {
	private static final class Job {
		final PictureCopy copy;
		final Consumer<NativeImage> then;
		CompletableFuture<Void> reading;

		Job(PictureCopy copy, Consumer<NativeImage> then) {
			this.copy = copy;
			this.then = then;
		}

		void start() {
			long from = copy.open();
			int width = copy.width(), height = copy.height();
			boolean fromTop = copy.fromTop(), blueFirst = copy.blueFirst();
			reading = CompletableFuture.runAsync(() -> then.accept(read(from, width, height, fromTop, blueFirst)), Util.ioPool());
		}

		void end() {
			copy.close();
			if (reading.isCompletedExceptionally()) reading.exceptionally(e -> {
				PneumonoClient.LOGGER.warn("Couldn't read the picture for a screenshot", e);
				return null;
			});
		}
	}

	private static final List<Job> JOBS = new ArrayList<>();

	private PictureReader() {}

	/**
	 * @param then gets the picture on another thread
	 * @return false if the game has to do it its own way
	 */
	public static boolean read(RenderTarget target, Consumer<NativeImage> then) {
		if (!Modules.FEWER_FREEZES.on()) return false;
		PictureCopy copy = ScreenCopy.of(target);
		if (copy == null) return false;
		JOBS.add(new Job(copy, then));
		return true;
	}

	/** Before each frame. */
	public static void frame() {
		for (int i = 0; i < JOBS.size(); i++) {
			Job job = JOBS.get(i);
			if (job.reading == null) {
				if (job.copy.done()) job.start();
			} else if (job.reading.isDone()) {
				job.end();
				JOBS.remove(i--);
			}
		}
	}

	/** The game closes, and the memory goes away with the graphics card. */
	public static void stop() {
		for (Job job : JOBS) {
			if (job.reading == null) {
				if (!job.copy.finish()) continue;
				job.start();
			}
			job.reading.exceptionally(e -> null).join();
			job.end();
		}
		JOBS.clear();
	}

	private static NativeImage read(long from, int width, int height, boolean fromTop, boolean blueFirst) {
		NativeImage picture = new NativeImage(width, height, false);
		long to = picture.getPointer(), row = width * 4L;
		for (int y = 0; y < height; y++) {
			long start = to + row * (fromTop ? y : height - 1 - y);
			// A whole row at once, because single pixels are what makes slow memory slow.
			MemoryUtil.memCopy(from + row * y, start, row);
			for (long at = start; at < start + row; at += 4) {
				int color = MemoryUtil.memGetInt(at);
				if (blueFirst) color = color & 0x0000FF00 | color >> 16 & 0xFF | (color & 0xFF) << 16;
				MemoryUtil.memPutInt(at, color | 0xFF000000);
			}
		}
		return picture;
	}
}
