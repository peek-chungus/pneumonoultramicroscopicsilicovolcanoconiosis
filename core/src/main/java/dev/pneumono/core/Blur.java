package dev.pneumono.core;

import java.util.Arrays;

/** Makes a small and blurred copy of a picture, for behind the menus. */
public final class Blur {
	private Blur() {}

	/**
	 * Each color is opacity, blue, green and red, as the graphics card wants it.
	 *
	 * @param smaller how many dots across and down become one
	 * @param toward a color, opacity, red, green and blue as usual, that all of it goes toward by this amount
	 */
	public static int[] of(int[] pixels, int width, int height, int smaller, int radius, int toward, float amount) {
		int w = width / smaller, h = height / smaller;
		float[][] parts = new float[3][w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				long red = 0, green = 0, blue = 0;
				for (int row = 0; row < smaller; row++) {
					for (int i = 0, at = (y * smaller + row) * width + x * smaller; i < smaller; i++, at++) {
						red += pixels[at] & 255;
						green += pixels[at] >> 8 & 255;
						blue += pixels[at] >> 16 & 255;
					}
				}
				parts[0][y * w + x] = red / (float) (smaller * smaller);
				parts[1][y * w + x] = green / (float) (smaller * smaller);
				parts[2][y * w + x] = blue / (float) (smaller * smaller);
			}
		}
		int[] result = new int[w * h];
		Arrays.fill(result, 0xFF000000);
		for (int c = 0; c < 3; c++) {
			// Three times the average of the neighbors is close to a real blur.
			for (int i = 0; i < 3; i++) {
				parts[c] = average(parts[c], w, h, radius, 1, w);
				parts[c] = average(parts[c], h, w, radius, w, 1);
			}
			int to = toward >> 16 - 8 * c & 255;
			for (int i = 0; i < result.length; i++) result[i] |= Math.round(parts[c][i] + (to - parts[c][i]) * amount) << 8 * c;
		}
		return result;
	}

	private static float[] average(float[] from, int length, int lines, int radius, int step, int nextLine) {
		float[] to = new float[from.length];
		for (int line = 0; line < lines; line++) {
			int start = line * nextLine;
			float sum = 0;
			for (int i = -radius; i <= radius; i++) sum += from[start + Math.clamp(i, 0, length - 1) * step];
			for (int i = 0; i < length; i++) {
				to[start + i * step] = sum / (2 * radius + 1);
				sum += from[start + Math.min(length - 1, i + radius + 1) * step] - from[start + Math.max(0, i - radius) * step];
			}
		}
		return to;
	}
}
