package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutlineTest {
	/** The number of dots that are covered, with half ones as halves. */
	private static double area(byte[] dots) {
		double sum = 0;
		for (byte dot : dots) sum += (dot & 255) / 255.0;
		return sum;
	}

	@Test
	void fillsWhatIsInsideAndLeavesHoles() {
		assertEquals(64, area(Outline.of("M2 2H10V10H2Z").fill(24, 24, 1)), 0.1);
		assertEquals(256, area(Outline.of("M2 2H10V10H2Z").fill(24, 24, 2)), 0.1);
		assertEquals(64 - 16, area(Outline.of("M2 2H10V10H2Z M4 4V8H8V4Z").fill(24, 24, 1)), 0.1, "the other way around is a hole");
		assertEquals(Math.PI * 64, area(Outline.of("O12 12 8").fill(24, 24, 1)), 2);
		assertEquals(20 * 10 - (4 - Math.PI) * 9, area(Outline.of("R2 5 20 10 3").fill(24, 24, 1)), 1);
	}

	@Test
	void cutsOffWhatIsOutsideOfThePicture() {
		assertEquals(4 * 4, area(Outline.of("M-10 -10H4V4H-10Z").fill(8, 8, 1)), 0.1);
		assertEquals(64, area(Outline.of("M-10 -10H40V40H-10Z").fill(8, 8, 1)), 0.1);
		assertEquals(0, area(Outline.of("M20 20L30 30").stroke(8, 8, 1, 2)), 0);
	}

	@Test
	void drawsLinesWithRoundEnds() {
		byte[] dots = Outline.of("M4 8H20").stroke(24, 16, 1, 2);
		assertEquals(16 * 2 + Math.PI, area(dots), 1);
		assertEquals(255, dots[8 * 24 + 12] & 255);
		assertEquals(0, dots[4 * 24 + 12]);
		assertEquals(Math.PI, area(Outline.of("M8 8L8 8").stroke(16, 16, 1, 2)), 0.6, "a point is a round dot");
	}

	@Test
	void readsArcsAndCurves() {
		double circle = area(Outline.of("M4 12A8 8 0 0 1 20 12A8 8 0 0 1 4 12Z").fill(24, 24, 1));
		assertEquals(Math.PI * 64, circle, 2);
		double small = area(Outline.of("M12 4A8 8 0 0 1 20 12L12 12Z").fill(24, 24, 1)), big = area(Outline.of("M12 4A8 8 0 1 0 20 12L12 12Z").fill(24, 24, 1));
		assertEquals(Math.PI * 16, small, 1);
		assertEquals(Math.PI * 48, big, 2);
		// More numbers go on with the same command.
		assertEquals(area(Outline.of("M2 2L10 2L10 10Z").fill(24, 24, 1)), area(Outline.of("M2 2 10 2 10 10Z").fill(24, 24, 1)), 0);
	}

	@Test
	void saysWhatItCannotRead() {
		assertThrows(IllegalArgumentException.class, () -> Outline.of("M2 2Q4 4 6 2"));
		assertThrows(IllegalArgumentException.class, () -> Outline.of("2 2"));
	}

	/** Each of them can be read and stays within its field of 24, also with the width of its lines. */
	@Test
	void picturesOfTheMenus() throws IOException {
		int count = 0;
		for (String line : Files.readAllLines(Path.of("../common/src/main/resources/assets/pneumono/icons.txt"))) {
			if (line.isBlank() || line.startsWith("#")) continue;
			String[] pieces = line.split("\\|");
			assertTrue(pieces.length > 1, line);
			for (int i = 1; i < pieces.length; i++) {
				String path = pieces[i].strip().replaceFirst("^~\\s*", "").replaceFirst("^\\*\\s*", "");
				byte[] dots = Outline.of(path).stroke(24, 24, 1, 1.75F);
				assertTrue(area(dots) > 1, pieces[0] + " has an empty part");
				for (int at = 0; at < 24; at++) {
					int edge = Math.max(Math.max(dots[at] & 255, dots[23 * 24 + at] & 255), Math.max(dots[at * 24] & 255, dots[at * 24 + 23] & 255));
					assertTrue(edge < 200, pieces[0] + " touches the edge of its field");
				}
			}
			count++;
		}
		assertTrue(count > 40, "only " + count);
	}
}
