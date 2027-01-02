package dev.pneumono.client;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.HashMap;
import java.util.Map;

/**
 * Remembers in which order the letters of a text are drawn. Some languages run from right to left, so the game works
 * this out for every plain text in every frame, even for the numbers on items. Render thread only.
 */
public final class TextOrder {
	/** Texts that keep changing, like coordinates, would otherwise add up forever. */
	private static final int MOST = 512;
	private static final Map<String, FormattedCharSequence> KNOWN = new HashMap<>();
	/** The game makes a new one of these whenever the language changes. */
	private static Language language;

	private TextOrder() {}

	/** For measuring a text, which happens in every frame as well. */
	public static FormattedCharSequence of(String text) {
		Language now = Language.getInstance();
		if (!Modules.FAST_DRAWING.on()) return now.getVisualOrder(FormattedText.of(text));
		FormattedCharSequence order = get(now, text);
		if (order == null) put(text, order = now.getVisualOrder(FormattedText.of(text)));
		return order;
	}

	/** The order from an earlier frame, or null. */
	public static FormattedCharSequence get(Language now, String text) {
		if (now != language) {
			KNOWN.clear();
			language = now;
		}
		return KNOWN.get(text);
	}

	/** Texts look another way from now on. */
	static void forget() {
		KNOWN.clear();
	}

	/** Only right after {@link #get}, which notices a new language. */
	public static void put(String text, FormattedCharSequence order) {
		if (KNOWN.size() >= MOST) KNOWN.clear();
		KNOWN.put(text, order);
	}
}
