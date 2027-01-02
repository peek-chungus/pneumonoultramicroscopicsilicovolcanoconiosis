package dev.pneumono.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Damaged and strange files: reading them must never crash or hang the game, and must not cost good data. */
class BadFileTest {
	private static final class Box extends HudModule {
		final Setting.Num size = add(new Setting.Num("size", "Size", 5, 0, 10, 1));
		final Setting.Choice<Theme> theme = add(new Setting.Choice<>("theme", "Theme", Theme.OBSIDIAN));

		Box(String id) {
			super(id, id, id, false, HudPosition.Anchor.START, HudPosition.Anchor.START, 4, 4);
		}
	}

	/** Reads one file with every reader, saves again, and checks that what was saved can be read. */
	private static void readAll(Path file, byte[] content) throws IOException {
		Files.write(file, content);
		Box box = new Box("fps");
		new Config(file).load(List.of(box));
		assertTrue(box.size.get() >= 0 && box.size.get() <= 10 && box.scale.get() >= 0.5 && box.scale.get() <= 3);
		int x = box.position.x(1000, 50, 50);
		assertTrue(x >= 0 && x <= 950);
		assertEquals(HudPreset.of(List.of(box)), HudPreset.parse(HudPreset.of(List.of(box)).code()));
		PresetStore presets = new PresetStore(file);
		try {
			presets.load();
		} catch (IOException expected) {
			// Reported to the player.
		}
		new Config(file).save(List.of(box));
		Box again = new Box("fps");
		assertEquals(List.of(), new Config(file).load(List.of(again)));
		assertEquals(HudPreset.of(List.of(box)), HudPreset.of(List.of(again)));
	}

	@Test void strangeFilesNeverCrashOrHang(@TempDir Path dir) {
		String code = HudPreset.of(List.of(new Box("fps"))).code();
		List<String> values = List.of("null", "[]", "{}", "[[]]", "\"\"", "\"yes\"", "true", "-1", "1e999", "1e999999999", "-1e-999999999", "NaN", "Infinity", "99999999999999999999",
				"9".repeat(100_000), "[".repeat(100_000), "{\"a\":".repeat(100_000), "[".repeat(200) + "]".repeat(200), "\"" + code + "\"", "\"\\ud800\"", "\"\\u0000\"");
		List<byte[]> files = new ArrayList<>();
		for (String s : List.of("", " ", "\ufeff{}", "\0\0\0\0", "{", "}", "{}{}")) files.add(s.getBytes(StandardCharsets.UTF_8));
		files.add(new byte[]{(byte) 0xff, (byte) 0xfe, '{', 0, '}', 0});
		files.add("{\"caf\u00e9\":1}".getBytes(StandardCharsets.ISO_8859_1));
		for (String v : values) {
			files.add(v.getBytes(StandardCharsets.UTF_8));
			for (String shape : List.of("{\"fps\":%s,\"asked\":true,\"AUTO\":%s}", "{\"fps\":{\"enabled\":%s,\"size\":%s,\"theme\":%s,\"scale\":%s},\"AUTO\":{\"x\":%s}}",
					"{\"fps\":{\"position\":{\"h\":\"START\",\"v\":\"END\",\"dx\":%s,\"dy\":%s}},\"asked\":%s,\"AUTO\":{\"x\":[%s,%s]}}", "{\"fps\":{\"position\":{\"h\":%s}}}")) {
				files.add(shape.replace("%s", v).getBytes(StandardCharsets.UTF_8));
			}
		}
		assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
			int i = 0;
			for (byte[] f : files) {
				i++;
				try {
					readAll(dir.resolve("a.json"), f);
				} catch (Throwable t) {
					throw new AssertionError("file " + i + ": " + new String(f, 0, Math.min(200, f.length), StandardCharsets.ISO_8859_1), t);
				}
			}
		});
	}

	@Test void randomDamageNeverCrashes(@TempDir Path dir) throws Exception {
		Random random = new Random(8675309);
		Box box = new Box("fps");
		new Config(dir.resolve("good.json")).save(List.of(box));
		String config = Files.readString(dir.resolve("good.json"));
		String code = HudPreset.of(List.of(box)).code();
		String tune = "{\"asked\":true,\"AUTO\":{\"clouds\":[\"FANCY\",\"OFF\"]},\"Mine\":\"" + code + "\"}";
		for (int i = 0; i < 1500; i++) {
			byte[] bytes = (i % 2 == 0 ? config : tune).getBytes(StandardCharsets.UTF_8);
			for (int n = random.nextInt(4); n >= 0; n--) {
				if (random.nextInt(4) == 0) bytes = Arrays.copyOf(bytes, random.nextInt(bytes.length + 1));
				else if (bytes.length > 0) bytes[random.nextInt(bytes.length)] = (byte) (random.nextBoolean() ? "{}[]\",:0-.eE".charAt(random.nextInt(12)) : random.nextInt(256));
			}
			byte[] damaged = bytes;
			assertDoesNotThrow(() -> readAll(dir.resolve("a.json"), damaged), () -> new String(damaged, StandardCharsets.ISO_8859_1));
			try {
				HudPreset.parse(new String(damaged, StandardCharsets.ISO_8859_1).replace("{\"asked\":true,", "pneumo-hud-1/"));
			} catch (IllegalArgumentException expected) {
				// The message is for the player.
			}
		}
	}

	@Test void foldersInTheWayAreReported(@TempDir Path dir) throws Exception {
		Path file = Files.createDirectories(dir.resolve("a.json/full")).getParent();
		assertEquals(1, new Config(file).load(List.of(new Box("fps"))).size());
		assertThrows(IOException.class, () -> new Config(file).save(List.of(new Box("fps"))));
		assertThrows(IOException.class, () -> new PresetStore(file).load());
	}

	/** Linux also replaces files that are open, so an empty folder stands for one that Windows doesn't replace yet. */
	@Test void filesInUseAreReplacedAMomentLater(@TempDir Path dir) throws Exception {
		Path file = Files.createDirectory(dir.resolve("a.json"));
		Thread otherProgram = new Thread(() -> {
			while (!Files.exists(dir.resolve("a.json.tmp"))) Thread.onSpinWait();
			file.toFile().delete();
		});
		otherProgram.start();
		WholeFile.save(file, "new");
		otherProgram.join();
		assertEquals("new", Files.readString(file));
	}

	@Test void presetsThisVersionCannotReadSurviveASave(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("p.json");
		Setup preset = Setup.of(List.of(new Box("fps")));
		String newer = "magma-2-fromANewerClient";
		Files.writeString(f, "{\"Newer\":\"" + newer + "\",\"Mine\":\"" + preset.code() + "\"}");
		PresetStore store = new PresetStore(f);
		store.load();
		assertEquals(List.of("Mine"), List.copyOf(store.all().keySet()));
		store.put("Another", preset);
		assertTrue(Files.readString(f).contains(newer), Files.readString(f));
		store.put("Newer", preset);
		assertFalse(Files.readString(f).contains(newer));
		store.load();
		assertEquals(preset, store.all().get("Newer"));
	}

	@Test void settingsOfAnotherVersionSurviveASave(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{\"fps\":{\"size\":7,\"not_here\":3},\"other_module\":{\"enabled\":true}}");
		Config config = new Config(f);
		Box box = new Box("fps");
		assertEquals(List.of(), config.load(List.of(box)));
		box.size.set(8.0);
		config.save(List.of(box));
		JsonObject saved = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
		assertEquals(8, saved.getAsJsonObject("fps").get("size").getAsInt());
		assertEquals(3, saved.getAsJsonObject("fps").get("not_here").getAsInt());
		assertTrue(saved.getAsJsonObject("other_module").get("enabled").getAsBoolean());
	}

	@Test void aSettingPutBackToItsDefaultIsForgotten(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{\"version\":2,\"fps\":{\"size\":7,\"position\":{\"h\":\"END\",\"v\":\"END\",\"dx\":0,\"dy\":0}}}");
		Config config = new Config(f);
		Box box = new Box("fps");
		config.load(List.of(box));
		box.size.reset();
		box.position.reset();
		config.save(List.of(box));
		assertEquals("{\"version\":2}", Files.readString(f).replaceAll("\\s", ""));
	}
}
