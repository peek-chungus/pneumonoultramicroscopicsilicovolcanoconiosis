package dev.pneumono.core;

import dev.pneumono.core.NameAlias.Part;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NameAliasTest {
	private static String of(String text) {
		return NameAlias.replace(text, "Dan_1", "Someone Else");
	}

	@Test void everyWholeNameIsReplaced() {
		assertEquals("<Someone Else> hi Someone Else, @Someone Else!", of("<Dan_1> hi dan_1, @DAN_1!"));
		assertEquals("Someone Else", of("Dan_1"));
		assertEquals("Someone Else's bed", of("Dan_1's bed"));
	}

	@Test void otherNamesStay() {
		for (String text : List.of("", "Dan", "Dan_12", "xDan_1", "Dan_1_", "_Dan_1")) assertSame(text, of(text));
	}

	@Test void colorsAndOtherLanguagesTouchTheName() {
		assertEquals("§aSomeone Else§r joined", of("§aDan_1§r joined"));
		assertEquals("Someone Else加入了游戏", of("Dan_1加入了游戏"));
	}

	private static List<Part<Integer>> parts(String... texts) {
		return java.util.stream.IntStream.range(0, texts.length).mapToObj(i -> new Part<>(i, texts[i])).toList();
	}

	private static String join(List<Part<Integer>> parts) {
		return String.join("|", parts.stream().map(p -> p.style() + p.text()).toList());
	}

	@Test void theLookOfANameStays() {
		assertEquals("0[VIP] |1Someone Else|2: hello Someone Else", join(NameAlias.replace(parts("[VIP] ", "Dan_1", ": hello Dan_1"), "Dan_1", "Someone Else")));
		List<Part<Integer>> none = parts("[VIP] ", "Dan", ": hello");
		assertSame(none, NameAlias.replace(none, "Dan_1", "x"));
	}

	@Test void aNameInManyColorsKeepsThem() {
		assertEquals("0<|1ab|2cd|3ef|4gh|5ij|6>", join(NameAlias.replace(parts("<", "D", "a", "n", "_", "1", ">"), "Dan_1", "abcdefghij")));
		assertEquals("0<|3x|6> y", join(NameAlias.replace(parts("<", "D", "an", "_1", "", "", "> y"), "Dan_1", "x")));
		assertEquals("0a Someone|1 Else b", join(NameAlias.replace(parts("a Dan", "_1 b"), "Dan_1", "Someone Else")));
		// Two in a row, with a letter that is two chars long.
		assertEquals("0😀 😀", join(NameAlias.replace(parts("Dan_1 Dan_1"), "Dan_1", "😀")));
	}

	@Test void aTextSettingOnlyKeepsWhatFits() {
		Setting.Text text = new Setting.Text("name", "Name", "Player", 6);
		text.set("a§b\nc d\u0000");
		assertEquals("abc d", text.get());
		text.set("123456789");
		assertEquals("123456", text.get());
		assertThrows(RuntimeException.class, () -> text.load(new com.google.gson.JsonPrimitive(5)));
	}
}
