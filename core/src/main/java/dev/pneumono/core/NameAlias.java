package dev.pneumono.core;

import java.util.ArrayList;
import java.util.List;

/** Finds a player's name in a text and puts another one in its place. Only whole names count, in big or small letters. */
public final class NameAlias {
	/** A piece of a text and how it looks. */
	public record Part<S>(S style, String text) {}

	private NameAlias() {}

	/** Where the name starts, or -1. */
	public static int find(String text, String name, int from) {
		int length = name.length();
		if (length == 0) return -1;
		for (int at = from; at <= text.length() - length; at++) {
			if (text.regionMatches(true, at, name, 0, length) && !inName(text, at - 1) && (at + length == text.length() || !letter(text.charAt(at + length)))) return at;
		}
		return -1;
	}

	/** Whether this letter belongs to a longer name. The one after a § is a color. */
	private static boolean inName(String text, int at) {
		return at >= 0 && letter(text.charAt(at)) && (at == 0 || text.charAt(at - 1) != '§');
	}

	/** Only what a name can have. Languages without spaces write their own letters right next to a name. */
	private static boolean letter(char c) {
		return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
	}

	/** The same text, or one with the other name. */
	public static String replace(String text, String name, String alias) {
		int at = find(text, name, 0);
		if (at < 0) return text;
		StringBuilder out = new StringBuilder();
		int done = 0;
		for (; at >= 0; at = find(text, name, done)) {
			out.append(text, done, at).append(alias);
			done = at + name.length();
		}
		return out.append(text, done, text.length()).toString();
	}

	/**
	 * The same for a text in several looks. Some servers give each letter of a name its own color, and then the other name gets the
	 * same colors from its start to its end.
	 */
	public static <S> List<Part<S>> replace(List<Part<S>> parts, String name, String alias) {
		StringBuilder all = new StringBuilder();
		for (Part<S> part : parts) all.append(part.text);
		String text = all.toString();
		int at = find(text, name, 0);
		if (at < 0) return parts;
		int[] letters = alias.codePoints().toArray();
		List<Part<S>> out = new ArrayList<>();
		StringBuilder piece = new StringBuilder();
		int start = 0;
		for (Part<S> part : parts) {
			int end = start + part.text.length();
			piece.setLength(0);
			for (int i = start; i < end; ) {
				while (at >= 0 && at + name.length() <= i) at = find(text, name, at + name.length());
				if (at < 0 || at >= end) {
					piece.append(text, i, end);
					break;
				}
				if (at > i) {
					piece.append(text, i, at);
					i = at;
				}
				int to = Math.min(end, at + name.length());
				for (int letter = share(i - at, name, letters); letter < share(to - at, name, letters); letter++) piece.appendCodePoint(letters[letter]);
				i = to;
			}
			if (!piece.isEmpty()) out.add(new Part<>(part.style, piece.toString()));
			start = end;
		}
		return out;
	}

	private static int share(int letter, String name, int[] letters) {
		return letter * letters.length / name.length();
	}
}
