package dev.pneumono.core;

/** Makes a picture smaller, row by row, so that a large one never has to be in Java's memory as a whole. Each new dot is the average of those it covers. */
public final class Shrink {
	public final int width;
	public final int height;
	private final int fromWidth;
	private final int fromHeight;
	private final int[] result;
	private final int[] red;
	private final int[] green;
	private final int[] blue;
	private int row;
	private int made;
	private int rows;

	/** The result has the same shape and fits into the given size, but it is never larger than the picture. */
	public Shrink(int fromWidth, int fromHeight, int mostWidth, int mostHeight) {
		if (fromWidth < 1 || fromHeight < 1) throw new IllegalArgumentException("empty picture");
		this.fromWidth = fromWidth;
		this.fromHeight = fromHeight;
		double scale = Math.min(1, Math.min(mostWidth / (double) fromWidth, mostHeight / (double) fromHeight));
		width = Math.clamp(Math.round(fromWidth * scale), 1, fromWidth);
		height = Math.clamp(Math.round(fromHeight * scale), 1, fromHeight);
		result = new int[width * height];
		red = new int[width];
		green = new int[width];
		blue = new int[width];
	}

	/** Takes the next row from the top. The three lowest bytes of each dot are its colors, and the result has them in the same order. */
	public void add(int[] dots) {
		for (int x = 0, from = 0; x < width; x++) {
			int to = (int) ((x + 1L) * fromWidth / width);
			for (; from < to; from++) {
				int dot = dots[from];
				red[x] += dot & 255;
				green[x] += dot >> 8 & 255;
				blue[x] += dot >> 16 & 255;
			}
		}
		rows++;
		if (++row < (made + 1L) * fromHeight / height) return;
		for (int x = 0; x < width; x++) {
			int count = rows * (int) ((x + 1L) * fromWidth / width - (long) x * fromWidth / width), half = count / 2;
			result[made * width + x] = 0xFF000000 | (blue[x] + half) / count << 16 | (green[x] + half) / count << 8 | (red[x] + half) / count;
			red[x] = green[x] = blue[x] = 0;
		}
		rows = 0;
		made++;
	}

	/** Opaque, once every row was added. */
	public int[] result() {
		if (row != fromHeight) throw new IllegalStateException(row + " of " + fromHeight + " rows");
		return result;
	}
}
