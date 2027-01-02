package dev.pneumono.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pneumono.core.PlayStats.Count;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayStatsTest {
	private static final LocalDate DAY = LocalDate.of(2027, 1, 2);
	@TempDir Path folder;

	@Test
	void twoGamesAddUp() throws IOException {
		Path file = folder.resolve(".pneumono/stats.json");
		PlayStats one = new PlayStats(file), two = new PlayStats(file);
		one.save();
		assertFalse(Files.exists(file), "nothing happened yet");
		one.add(DAY, Count.SECONDS, 60);
		one.add(DAY, Count.STREAK, 4);
		two.add(DAY, Count.SECONDS, 5);
		two.add(DAY, Count.STREAK, 2);
		two.add(DAY.plusDays(1), Count.KILLS, 1);
		one.save();
		two.save();
		one.save();
		one.add(DAY, Count.SECONDS, 1);
		one.save();
		assertEquals("{\"format\":1,\"days\":{\"2027-01-02\":{\"seconds\":66,\"streak\":4},\"2027-01-03\":{\"kills\":1}}}", Files.readString(file));
	}

	@Test
	void damagedAndNewerFiles() throws IOException {
		Path file = folder.resolve("stats.json");
		for (String bad : new String[] {"", "{\"days\":", "[1]", "\0\0\0"}) {
			Files.writeString(file, bad);
			PlayStats stats = new PlayStats(file);
			stats.add(DAY, Count.KILLS, 1);
			stats.save();
			assertEquals(bad, Files.readString(folder.resolve("stats.json.broken")));
			assertEquals(1, kills(file));
		}
		Files.writeString(file, "{\"format\":2}");
		PlayStats stats = new PlayStats(file);
		stats.add(DAY, Count.KILLS, 1);
		stats.save();
		assertEquals("{\"format\":2}", Files.readString(file));
		Files.writeString(file, "{\"format\":1,\"days\":{\"2027-01-02\":{\"kills\":\"many\",\"later\":7}}}");
		stats.add(DAY, Count.KILLS, 1);
		stats.save();
		assertEquals(1, kills(file));
		assertTrue(Files.readString(file).contains("\"later\":7"), "what another version counts stays");
	}

	@Test
	void triesAgain() throws IOException {
		Path notAFolder = folder.resolve("in-the-way"), file = notAFolder.resolve("stats.json");
		Files.writeString(notAFolder, "");
		PlayStats stats = new PlayStats(file);
		stats.add(DAY, Count.KILLS, 1);
		assertThrows(IOException.class, stats::save);
		Files.delete(notAFolder);
		stats.add(DAY, Count.KILLS, 1);
		stats.save();
		assertEquals(2, kills(file));
	}

	private static long kills(Path file) throws IOException {
		JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		return root.getAsJsonObject("days").getAsJsonObject("2027-01-02").get("kills").getAsLong();
	}
}
