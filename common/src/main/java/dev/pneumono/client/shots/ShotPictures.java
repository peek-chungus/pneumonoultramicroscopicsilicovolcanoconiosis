package dev.pneumono.client.shots;

import com.mojang.blaze3d.platform.NativeImage;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.PaintPage;
import dev.pneumono.client.platform.Quads;
import dev.pneumono.core.Shrink;
import org.lwjgl.system.MemoryUtil;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Screenshots in the sizes that the menus show them in. A large one takes a good part of a tenth of a second to read, so other threads do
 * that, and only for what is still on the screen when its turn comes. What was not shown for a while is thrown away.
 */
public final class ShotPictures {
	private static final long SECOND = 1_000_000_000L;
	/** Asked for again in every frame that shows it, so nobody wants one that was not asked for this long. */
	private static final long WANTED = SECOND / 2;
	/** The graphics card may still draw one that was shown just now. */
	private static final long KEPT = 8 * SECOND, LEAST_KEPT = 2 * SECOND;
	private static final long MOST_DOTS = 30_000_000;
	/** Reading more than this in one picture would need gigabytes. */
	private static final long LARGEST = 150_000_000;

	private record Made(Picture picture, int width, int height, int[] dots) {}

	public static final class Picture {
		private final Shot shot;
		private final int mostWidth;
		private final int mostHeight;
		private volatile long asked;
		private boolean waits;
		private boolean broken;
		private PaintPage page;
		private int width;
		private int height;
		private int left, top, wide, high, corner, color;
		private Quads quads;

		private Picture(Shot shot, int mostWidth, int mostHeight) {
			this.shot = shot;
			this.mostWidth = mostWidth;
			this.mostHeight = mostHeight;
		}

		public boolean ready() {
			return page != null;
		}

		/** The file is damaged, or not a picture. */
		public boolean broken() {
			return broken;
		}

		public int width() {
			return width;
		}

		public int height() {
			return height;
		}

		private long dots() {
			return (long) width * height;
		}

		/** What was drawn last, if it was at this very place and in this color. So a picture that rests needs no new memory. */
		public Quads kept(int left, int top, int width, int height, int corner, int color) {
			if (quads != null && this.left == left && this.top == top && wide == width && high == height && this.corner == corner && this.color == color) return quads;
			this.left = left;
			this.top = top;
			wide = width;
			high = height;
			this.corner = corner;
			this.color = color;
			quads = null;
			return null;
		}

		/** Rectangles with parts of the picture, as {@link Quads} wants them, for the place that {@link #kept} was just asked for. */
		public Quads keep(float[] places) {
			int[] colors = new int[places.length / 4];
			Arrays.fill(colors, color);
			return quads = new Quads(page, places, colors);
		}
	}

	/** Each in the few sizes that were asked for. */
	private static final Map<Shot, List<Picture>> PICTURES = new HashMap<>();
	private static final ConcurrentLinkedQueue<Made> MADE = new ConcurrentLinkedQueue<>();
	private static final ThreadPoolExecutor READERS = new ThreadPoolExecutor(2, 2, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
		Thread thread = new Thread(task, "Screenshot reader");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});

	static {
		READERS.allowCoreThreadTimeOut(true);
	}

	private ShotPictures() {}

	/** The picture in about this size, in dots of the monitor. It is not {@link Picture#ready} at first. Ask for it in every frame. */
	public static Picture get(Shot shot, int mostWidth, int mostHeight) {
		Picture picture = find(PICTURES.computeIfAbsent(shot, s -> new ArrayList<>(2)), shot, mostWidth, mostHeight);
		picture.asked = System.nanoTime();
		if (picture.page == null && !picture.broken && !picture.waits) {
			picture.waits = true;
			READERS.execute(() -> make(picture));
		}
		return picture;
	}

	private static Picture find(List<Picture> sizes, Shot shot, int mostWidth, int mostHeight) {
		for (int i = 0; i < sizes.size(); i++) {
			Picture picture = sizes.get(i);
			if (picture.mostWidth == mostWidth && picture.mostHeight == mostHeight) return picture;
		}
		Picture picture = new Picture(shot, mostWidth, mostHeight);
		sizes.add(picture);
		return picture;
	}

	private static void make(Picture picture) {
		if (System.nanoTime() - picture.asked > WANTED) {
			MADE.add(new Made(picture, 0, 0, null));
			return;
		}
		Made made;
		try {
			made = read(picture);
		} catch (IOException | RuntimeException | OutOfMemoryError e) {
			PneumonoClient.LOGGER.warn("Could not show the screenshot {}: {}", picture.shot.file(), e.toString());
			made = new Made(picture, -1, -1, null);
		}
		MADE.add(made);
	}

	private static Made read(Picture picture) throws IOException {
		try (NativeImage image = open(picture.shot.file())) {
			int width = image.getWidth(), height = image.getHeight();
			Shrink shrink = new Shrink(width, height, picture.mostWidth, picture.mostHeight);
			IntBuffer dots = MemoryUtil.memIntBuffer(image.getPointer(), width * height);
			int[] row = new int[width];
			for (int y = 0; y < height; y++) {
				dots.get(row);
				shrink.add(row);
			}
			return new Made(picture, shrink.width, shrink.height, shrink.result());
		}
	}

	/** Any program can have put a file there, so its size is looked at before anything is read. */
	static NativeImage open(Path file) throws IOException {
		try (DataInputStream start = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 32))) {
			start.skipNBytes(16);
			long width = start.readInt(), height = start.readInt();
			if (width < 1 || height < 1 || width * height > LARGEST) throw new IOException("a picture of " + width + " x " + height);
		}
		try (InputStream in = Files.newInputStream(file)) {
			return NativeImage.read(in);
		}
	}

	/** In every frame that shows some. Hands what is ready to the graphics card, one after the other so that no frame gets long. */
	public static void frame() {
		long dots = 0;
		for (Made made; dots < 500_000 && (made = MADE.poll()) != null; ) {
			Picture picture = made.picture;
			picture.waits = false;
			picture.broken = made.width < 0;
			if (made.dots == null) continue;
			picture.width = made.width;
			picture.height = made.height;
			picture.page = new PaintPage("pneumono:screenshot", made.width, made.height);
			picture.page.write(made.dots, 0, 0, made.width, made.height);
			dots += made.dots.length;
		}
	}

	/** Once per game tick. */
	public static void tick() {
		if (PICTURES.isEmpty()) return;
		// A menu that is closed while they are read shows no more frames.
		frame();
		long now = System.nanoTime(), dots = 0;
		List<Picture> left = new ArrayList<>();
		for (List<Picture> sizes : PICTURES.values()) left.addAll(sizes);
		left.sort(Comparator.comparingLong(p -> p.asked));
		for (Picture picture : left) dots += picture.dots();
		// The one that nobody has seen for the longest time goes first.
		for (Picture picture : left) {
			long unseen = now - picture.asked;
			if (picture.waits || unseen <= KEPT && (dots <= MOST_DOTS || unseen < LEAST_KEPT)) continue;
			dots -= picture.dots();
			close(picture);
			List<Picture> sizes = PICTURES.get(picture.shot);
			sizes.remove(picture);
			if (sizes.isEmpty()) PICTURES.remove(picture.shot);
		}
	}

	private static void close(Picture picture) {
		if (picture.page != null) picture.page.close();
		picture.page = null;
		picture.quads = null;
	}

	/** How many are on the graphics card. Only the test reads it. */
	public static long ready() {
		return PICTURES.values().stream().flatMap(List::stream).filter(Picture::ready).count();
	}
}
