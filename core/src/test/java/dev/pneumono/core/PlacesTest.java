package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacesTest {
	private static String spans(Places places) {
		return IntStream.range(0, places.spans()).mapToObj(s -> places.from(s) + "-" + places.to(s)).toList().toString();
	}

	@Test
	void placesNextToEachOtherAreOneSpan() {
		Places places = new Places(10);
		assertEquals("[]", spans(places));
		for (int place : List.of(0, 1, 2, 5, 7, 8)) places.add(place);
		assertEquals("[0-3, 5-6, 7-9]", spans(places));
		places.clear();
		places.add(9);
		assertEquals("[9-10]", spans(places));
	}

	@Test
	void everySecondPlaceFits() {
		for (int size = 1; size < 20; size++) {
			Places places = new Places(size);
			for (int i = 0; i < size; i += 2) places.add(i);
			assertEquals((size + 1) / 2, places.spans());
			assertEquals("[0-" + size + "]", spans(Places.all(size)));
		}
	}
}
