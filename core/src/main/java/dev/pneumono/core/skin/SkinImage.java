package dev.pneumono.core.skin;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

/** The picture of a skin. */
public final class SkinImage {
	public static final int SIDE = 64;
	/** The picture with the largest file is a good deal smaller than this. */
	public static final int MOST_BYTES = 200_000;
	private static final int OLD_HEIGHT = 32;
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

	/** As it came, 32 or 64 rows. */
	private final int[] raw;
	/** As the game shows it, always 64 rows. Each pixel is opacity, red, green and blue. */
	private final int[] pixels;

	private SkinImage(int[] raw) {
		this.raw = raw;
		pixels = shown(raw);
	}

	/** Anything can be in the file, so its size is looked at before the rest. */
	public static SkinImage read(byte[] file) throws SkinProblem {
		if (file.length < 24 || !Arrays.equals(file, 0, PNG.length, PNG, 0, PNG.length)) throw new SkinProblem("That is not a PNG picture");
		int width = number(file, 16), height = number(file, 20);
		if (width != SIDE || height != SIDE && height != OLD_HEIGHT) throw new SkinProblem("A skin is 64 x 64 pixels, and this picture is " + Integer.toUnsignedString(width) + " x " + Integer.toUnsignedString(height));
		if (file.length > MOST_BYTES) throw new SkinProblem("This file is too large for a skin");
		BufferedImage image;
		ImageReader reader = ImageIO.getImageReadersByFormatName("png").next();
		try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
			reader.setInput(in, true, true);
			image = reader.read(0);
		} catch (IOException | RuntimeException e) {
			throw new SkinProblem("This picture is damaged");
		} finally {
			reader.dispose();
		}
		return new SkinImage(image.getRGB(0, 0, width, height, null, 0, width));
	}

	private static int number(byte[] file, int at) {
		return (file[at] & 255) << 24 | (file[at + 1] & 255) << 16 | (file[at + 2] & 255) << 8 | file[at + 3] & 255;
	}

	/** A file with nothing in it but the picture. */
	public byte[] png() {
		BufferedImage image = new BufferedImage(SIDE, raw.length / SIDE, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, SIDE, raw.length / SIDE, raw, 0, SIDE);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		// Java makes a file on the disk for this otherwise.
		try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
			ImageIO.write(image, "png", stream);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return out.toByteArray();
	}

	int pixel(int x, int y) {
		return pixels[y * SIDE + x];
	}

	/** Two skins with the same look have the same one, whatever program saved them. */
	public int look() {
		return Arrays.hashCode(pixels);
	}

	public boolean looksLike(SkinImage other) {
		return Arrays.equals(pixels, other.pixels);
	}

	/** Whether it was painted for arms that are three pixels wide. The pixels for the fourth one are empty then, or all black or white. */
	public boolean slim() {
		if (raw.length != SIDE * SIDE) return false;
		int first = raw[20 * SIDE + 54];
		boolean empty = true, same = (first & 0xFFFFFF) == 0 || (first & 0xFFFFFF) == 0xFFFFFF;
		for (int y = 20; y < 32; y++) {
			for (int x = 54; x < 56; x++) {
				int pixel = raw[y * SIDE + x];
				empty &= pixel >>> 24 == 0;
				same &= pixel == first;
			}
		}
		// A black sleeve of a wide arm goes on to the next pixels.
		boolean sleeve = true;
		for (int y = 20; y < 32; y++) sleeve &= raw[y * SIDE + 53] == first;
		return empty || same && !sleeve;
	}

	/** The same as the game does with every skin that it loads. */
	private static int[] shown(int[] raw) {
		int[] out = Arrays.copyOf(raw, SIDE * SIDE);
		boolean old = raw.length < out.length;
		if (old) {
			// The left leg and the left arm are the right ones in a mirror.
			for (int[] part : new int[][] {{4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12}, {4, 20, 16, 32, 4, 12}, {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12},
					{44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4}, {40, 20, 0, 32, 4, 12}, {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}}) {
				for (int y = 0; y < part[5]; y++) for (int x = 0; x < part[4]; x++) {
					out[(part[1] + part[3] + y) * SIDE + part[0] + part[2] + part[4] - 1 - x] = out[(part[1] + y) * SIDE + part[0] + x];
				}
			}
		}
		opaque(out, 0, 0, 32, 16);
		if (old) withoutSolidHat(out);
		opaque(out, 0, 16, 64, 32);
		opaque(out, 16, 48, 48, 64);
		return out;
	}

	private static void opaque(int[] out, int left, int top, int right, int bottom) {
		for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) out[y * SIDE + x] |= 0xFF000000;
	}

	/** Old programs could not save see-through pixels, so a hat without any is none. */
	private static void withoutSolidHat(int[] out) {
		for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) if (out[y * SIDE + x] >>> 24 < 128) return;
		for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) out[y * SIDE + x] &= 0xFFFFFF;
	}
}
