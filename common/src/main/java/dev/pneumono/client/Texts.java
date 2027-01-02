package dev.pneumono.client;

import dev.pneumono.client.platform.TextRun;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Remembers the texts of the last moments. The game looks up every letter of every text in every frame, and then draws each letter as a thing
 * of its own. Most texts are the same as in the frame before, so this keeps them for one or two ticks, and draws all letters of a text that
 * come from the same page of a font as one thing, a {@link LetterRun}. Render thread only.
 */
public final class Texts {
	/** The game's own prepared text, which gives those runs to everything that only draws it. */
	public interface Prepared {
		void pneumono$runs(TextRenderable[] runs);
	}

	/** Marks what only draws the letters of a text. Others want to know about each one, like what is under the mouse. */
	public interface Drawing {}

	/** Everything that decides how a text looks. */
	private static final class Kept {
		private Font font;
		private FormattedCharSequence letters;
		private float x, y;
		private int color, background;
		private boolean shadow, empty;

		private Font.PreparedText text;
		private int until;
		/** Whether it was needed again, and whether it looks the same each time. */
		private boolean known, steady;

		private Kept set(Font font, FormattedCharSequence letters, float x, float y, int color, boolean shadow, boolean empty, int background) {
			this.font = font;
			this.letters = letters;
			this.x = x;
			this.y = y;
			this.color = color;
			this.shadow = shadow;
			this.empty = empty;
			this.background = background;
			return this;
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Kept k && letters == k.letters && x == k.x && y == k.y && color == k.color && background == k.background && shadow == k.shadow && empty == k.empty && font == k.font;
		}

		@Override
		public int hashCode() {
			return ((System.identityHashCode(letters) * 31 + Float.floatToRawIntBits(x)) * 31 + Float.floatToRawIntBits(y)) * 31 + color;
		}
	}

	/** Sorts the letters of a text into runs. */
	private static final class Runs implements Font.GlyphVisitor {
		private final List<TextRenderable> all = new ArrayList<>(), run = new ArrayList<>();
		private boolean steady = true;

		@Override
		public void acceptGlyph(TextRenderable.Styled letter) {
			if (letter.style().isObfuscated()) steady = false; // It is another letter each time.
			acceptEffect(letter);
		}

		@Override
		public void acceptEffect(TextRenderable letter) {
			// Heads and pictures in a text can still change.
			if (letter.getClass().getEnclosingClass() != BakedSheetGlyph.class || OtherMods.change(letter.getClass())) steady = false;
			if (!steady) return;
			if (!run.isEmpty() && run.getFirst().renderType(Font.DisplayMode.NORMAL) != letter.renderType(Font.DisplayMode.NORMAL)) end();
			run.add(letter);
		}

		private void end() {
			if (!run.isEmpty()) all.add(new TextRun(run.toArray(TextRenderable[]::new)));
			run.clear();
		}
	}

	/** A mod could make new texts in every frame, which are never asked for again. */
	private static final int MOST = 4096;
	private static final Map<Kept, Kept> KNOWN = new HashMap<>();
	private static final Kept ASKED = new Kept();
	private static int tick;
	/** Changes whenever letters could have another size from then on. */
	public static int fonts;
	/** Whether another mod has a say in how letters look. It could give each one of a text its own color, and a new one in every frame. */
	private static boolean changed;

	private Texts() {}

	/** The same text from an earlier frame, or a new one. */
	public static Font.PreparedText get(Font font, FormattedCharSequence letters, float x, float y, int color, boolean shadow, boolean empty, int background, Supplier<Font.PreparedText> prepare) {
		if (changed) return prepare.get();
		if (tick != TickCache.tick) {
			tick = TickCache.tick;
			KNOWN.values().removeIf(k -> k.until < tick);
		}
		Kept kept = KNOWN.get(ASKED.set(font, letters, x, y, color, shadow, empty, background));
		if (kept == null) {
			if (KNOWN.size() >= MOST) return prepare.get();
			kept = new Kept().set(font, letters, x, y, color, shadow, empty, background);
			// Not all at once, or some frames would take longer than others.
			kept.until = tick + (System.identityHashCode(letters) & 1);
			KNOWN.put(kept, kept);
			return kept.text = prepare.get();
		}
		if (!kept.known) {
			kept.known = true;
			changed = OtherMods.change(kept.text.getClass()) || OtherMods.change(BakedSheetGlyph.class) || OtherMods.change(GlyphRenderTypes.class);
			if (changed) return prepare.get();
			if (kept.text instanceof Prepared text) {
				Runs runs = new Runs();
				kept.text.visit(runs);
				runs.end();
				kept.steady = runs.steady;
				if (kept.steady) text.pneumono$runs(runs.all.toArray(TextRenderable[]::new));
			}
		}
		return kept.steady ? kept.text : prepare.get();
	}

	/** The pages of a font are about to go away, and all letters with them. */
	public static void forget() {
		KNOWN.clear();
		fonts++;
	}
}
