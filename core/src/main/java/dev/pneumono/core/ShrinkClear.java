package dev.pneumono.core;

import java.util.Arrays;

/** Makes a picture with see-through parts smaller. Each new dot is the average of all it covers, so thin lines stay smooth. */
public final class ShrinkClear {
	private ShrinkClear() {}

	/** Each color is opacity and three colors, whichever they are. A dot counts as much as it can be seen. */
	public static int[] to(int[] pixels, int width, int height, int newWidth, int newHeight) {
		// First each row gets shorter, then each column.
		float[] rows = new float[newWidth * height * 4], sum = new float[4];
		float across = width / (float) newWidth, down = height / (float) newHeight;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < newWidth; x++) {
				float from = x * across, to = Math.min(width, from + across);
				int at = (y * newWidth + x) * 4;
				for (int i = (int) from; i < to; i++) {
					int color = pixels[y * width + i];
					float part = (Math.min(to, i + 1) - Math.max(from, i)) / across * (color >>> 24);
					rows[at] += part;
					for (int c = 1; c < 4; c++) rows[at + c] += part * (color >> 24 - 8 * c & 255);
				}
			}
		}
		int[] result = new int[newWidth * newHeight];
		for (int y = 0; y < newHeight; y++) {
			float from = y * down, to = Math.min(height, from + down);
			for (int x = 0; x < newWidth; x++) {
				Arrays.fill(sum, 0);
				for (int i = (int) from; i < to; i++) {
					float part = (Math.min(to, i + 1) - Math.max(from, i)) / down;
					for (int c = 0; c < 4; c++) sum[c] += part * rows[(i * newWidth + x) * 4 + c];
				}
				int color = Math.min(255, Math.round(sum[0])) << 24;
				if (sum[0] > 0) for (int c = 1; c < 4; c++) color |= Math.min(255, Math.round(sum[c] / sum[0])) << 24 - 8 * c;
				result[y * newWidth + x] = color;
			}
		}
		return result;
	}
}
