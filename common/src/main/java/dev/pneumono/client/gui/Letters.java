package dev.pneumono.client.gui;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** A smooth font. It makes pictures of letters in any size. Both are Rubik, cut down to the letters of Europe (see ofl.txt next to them). */
final class Letters {
	/** What the font calls the height of its capital letters, for a size of 1. */
	static final float CAPITAL = 0.7F;
	static final Letters REGULAR = new Letters("regular");
	static final Letters BOLD = new Letters("bold");

	/** A letter as dots, 0 where there is nothing and -1 (255) where all is covered. It starts this far from the place on the line. */
	record Picture(int width, int height, int left, int top, byte[] dots) {}

	private final STBTTFontinfo info = STBTTFontinfo.malloc();
	/** The font reads from here for as long as it is used, which is until the game ends. */
	private final ByteBuffer file;

	private static final float UNKNOWN = -1000;
	/** For each pair of letters. Asking the font takes longer. */
	private final Int2FloatOpenHashMap steps = new Int2FloatOpenHashMap();

	private Letters(String name) {
		steps.defaultReturnValue(UNKNOWN);
		try (InputStream in = Letters.class.getResourceAsStream("/assets/pneumono/letters/" + name + ".ttf")) {
			byte[] bytes = in.readAllBytes();
			file = MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
		} catch (IOException e) {
			throw new IllegalStateException("The font " + name + " can't be read", e);
		}
		if (!STBTruetype.stbtt_InitFont(info, file)) throw new IllegalStateException("The font " + name + " is broken");
	}

	/** Whether it has every letter of this text. The game's own font has all of them. */
	boolean has(String text) {
		for (int i = 0; i < text.length(); i++) if (Float.isNaN(next(text, i))) return false;
		return true;
	}

	private float scale(float size) {
		return STBTruetype.stbtt_ScaleForMappingEmToPixels(info, size);
	}

	/** How wide a text is, for a size of 1. */
	float width(String text) {
		float width = 0;
		for (int i = 0; i < text.length(); i++) width += next(text, i);
		return width;
	}

	/** How far the letter after this one is away, for a size of 1. Not a number if the font does not have the letter. */
	float next(String text, int i) {
		char letter = text.charAt(i), after = i + 1 < text.length() ? text.charAt(i + 1) : 0;
		int pair = letter << 16 | after;
		float known = steps.get(pair);
		if (known != UNKNOWN) return known;
		float step = Float.NaN;
		if (STBTruetype.stbtt_FindGlyphIndex(info, letter) != 0) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				IntBuffer advance = stack.mallocInt(1);
				STBTruetype.stbtt_GetCodepointHMetrics(info, letter, advance, null);
				step = (advance.get(0) + (after == 0 ? 0 : STBTruetype.stbtt_GetCodepointKernAdvance(info, letter, after))) * scale(1);
			}
		}
		steps.put(pair, step);
		return step;
	}

	/** Null for a letter without a picture, like the space. */
	Picture picture(char letter, int size) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer left = stack.mallocInt(1), top = stack.mallocInt(1), right = stack.mallocInt(1), bottom = stack.mallocInt(1);
			float scale = scale(size);
			STBTruetype.stbtt_GetCodepointBitmapBox(info, letter, scale, scale, left, top, right, bottom);
			int width = right.get(0) - left.get(0), height = bottom.get(0) - top.get(0);
			if (width <= 0 || height <= 0) return null;
			ByteBuffer dots = MemoryUtil.memCalloc(width * height);
			try {
				STBTruetype.stbtt_MakeCodepointBitmap(info, dots, width, height, width, scale, scale, letter);
				byte[] copy = new byte[width * height];
				dots.get(0, copy);
				return new Picture(width, height, left.get(0), top.get(0), copy);
			} finally {
				MemoryUtil.memFree(dots);
			}
		}
	}
}
