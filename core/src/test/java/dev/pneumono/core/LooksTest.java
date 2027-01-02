package dev.pneumono.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class LooksTest {
	private static HudModule box(String id) {
		return new HudModule(id, id, id, false, HudPosition.Anchor.START, HudPosition.Anchor.START, 4, 4);
	}

	/** Signs a body like a real code, the way someone writing a hostile one would. */
	private static String signed(String boxes) {
		String body = "pneumo-hud-1/" + boxes;
		CRC32 crc = new CRC32();
		crc.update(body.getBytes(StandardCharsets.UTF_8));
		return body + "/" + Long.toString(crc.getValue(), 36);
	}

	@Test void codeRoundTripsThroughAnotherClient() {
		HudModule a = box("fps");
		a.enabled.set(true);
		a.position.moveTo(900, 300, 1000, 600, 50, 20, 2, 2);
		a.scale.set(1.35);
		a.background.set(false);
		HudModule b = box("fps");
		HudPreset.parse("  " + HudPreset.of(List.of(a)).code() + "\n").apply(List.of(b));
		assertTrue(b.on());
		assertEquals(a.position.x(1000, 50, 50), b.position.x(1000, 50, 50));
		assertEquals(a.position.y(600, 20, 20), b.position.y(600, 20, 20));
		assertEquals(1.35, b.scale.get(), 1e-9);
		assertFalse(b.background.get());
	}

	@Test void applyTouchesOnlyLayout() {
		class Extra extends HudModule {
			final Setting.Num secret = add(new Setting.Num("secret", "Secret", 5, 0, 10, 1));

			Extra() {
				super("fps", "fps", "fps", false, HudPosition.Anchor.START, HudPosition.Anchor.START, 0, 0);
			}
		}
		Extra m = new Extra();
		HudModule other = box("other");
		m.secret.set(7.0);
		HudPreset.parse(signed("fps.1.EE.-4.-4.200.1/not_in_this_version.1.SS.0.0.100.1")).apply(List.of(m, other));
		assertTrue(m.on());
		assertEquals(7, m.secret.asInt());
		assertFalse(other.on());
	}

	@Test void hostileCodesAreRefused() {
		for (String boxes : List.of("", "fps", "fps.1.SS.4.4.100.1.9", "FPS.1.SS.4.4.100.1", "../x.1.SS.4.4.100.1", "fps.2.SS.4.4.100.1",
				"fps.1.SX.4.4.100.1", "fps.1.SS.99999.4.100.1", "fps.1.SS.4.4.9999.1", "fps.1.SS.4.4.0.1", "fps.1.SS.4e3.4.100.1", "fps.1.SS.\u0664.4.100.1",
				"fps.1.SS.4.4.100.1/fps.0.SS.4.4.100.1", "fps.1.SS.4.4.100.1/".repeat(70) + "a.1.SS.4.4.100.1")) {
			assertThrows(IllegalArgumentException.class, () -> HudPreset.parse(signed(boxes)), boxes);
		}
		StringBuilder many = new StringBuilder("a.1.SS.4.4.100.1");
		for (int i = 0; i < 64; i++) many.append("/a").append(i).append(".1.SS.4.4.100.1");
		assertThrows(IllegalArgumentException.class, () -> HudPreset.parse(signed(many.toString())));
	}

	@Test void damagedCodesAreRefused() {
		String code = HudPreset.of(List.of(box("fps"), box("cps"))).code();
		for (int i = 0; i < code.length(); i++) {
			String cut = code.substring(0, i);
			assertThrows(IllegalArgumentException.class, () -> HudPreset.parse(cut));
		}
		assertThrows(IllegalArgumentException.class, () -> HudPreset.parse(code.replace("cps", "fps")));
		assertThrows(IllegalArgumentException.class, () -> HudPreset.parse("hello"));
	}

	@Test void presetsAreKeptByName(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("sub/p.json");
		Setup preset = Setup.of(List.of(box("fps")));
		PresetStore store = new PresetStore(f);
		store.load();
		store.put("Mine <3", preset);
		store.put("Other", preset);
		store.remove("Other");
		PresetStore again = new PresetStore(f);
		again.load();
		assertEquals(List.of("Mine <3"), List.copyOf(again.all().keySet()));
		assertEquals(preset, again.all().get("Mine <3"));
		Files.writeString(f, "{\"ok\":\"" + preset.code() + "\",\"bad\":\"x\",\"worse\":[]}");
		again.load();
		assertEquals(List.of("ok"), List.copyOf(again.all().keySet()));
	}

	@Test void undoGoesBackAfterARestart(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("p.json");
		HudModule fps = box("fps");
		Setup mine = Setup.of(List.of(fps));
		fps.scale.set(2.0);
		Setup other = Setup.of(List.of(fps));
		PresetStore store = new PresetStore(f);
		store.load();
		assertFalse(store.canUndo(s -> true));
		store.put("Kept", mine);
		store.remember(mine);
		store.remember(other);
		PresetStore again = new PresetStore(f);
		again.load();
		assertEquals(List.of("Kept"), List.copyOf(again.all().keySet()));
		assertEquals(mine, again.undo(s -> !s.equals(other)));
		assertFalse(again.canUndo(s -> !s.equals(mine)));
		assertNull(again.undo(s -> !s.equals(mine)));
		for (int i = 0; i < 30; i++) again.remember(i % 2 == 0 ? mine : other);
		again.load();
		int steps = 0;
		for (Setup now = mine; now != null; steps++) {
			Setup was = now;
			now = again.undo(s -> !s.equals(was));
		}
		assertEquals(11, steps);
		Files.writeString(f, "{\"\":{\"undo\":[7]},\"ok\":\"" + mine.code() + "\"}");
		again.load();
		assertEquals(List.of("ok"), List.copyOf(again.all().keySet()));
	}

	@Test void everyThemeIsReadable() {
		for (Theme t : Theme.values()) {
			assertContrast(t, "text on panel", t.text, t.panel, 7);
			assertContrast(t, "text on hover", t.text, t.hover, 7);
			assertContrast(t, "dim on panel", t.dim, t.panel, 4.5);
			assertContrast(t, "accent on panel", t.accent, t.panel, 4.5);
			assertContrast(t, "text on accent", t.onAccent, t.accent, 4.5);
			assertContrast(t, "footer", 0xFFFFFFFF, t.ground, 7);
			for (double y = 0; y < 0.7; y += 0.05) {
				assertContrast(t, "title on sky " + y, t.text, t.sky(y), 4.5);
				assertContrast(t, "accent word on sky " + y, t.accent, t.sky(y), 3);
			}
		}
	}

	@Test void everyOwnColorIsReadable() {
		try {
			for (int hue = 0; hue < 360; hue += 15) for (double strength : new double[] {0, 0.5, 1}) for (double brightness : new double[] {0, 0.5, 1}) for (double tint : new double[] {0, 0.5, 1}) {
				Theme.custom(new Theme.Own(hue, strength, brightness, tint));
				everyThemeIsReadable();
			}
		} finally {
			Theme.custom(Theme.Own.DEFAULT);
		}
	}

	@Test void lookPicturesShowTheLook() {
		int[] white = new int[64 * 32];
		java.util.Arrays.fill(white, 0xFFFFFFFF);
		GlassPicture.Land land = new GlassPicture.Land(white, 64, 32);
		int middle = 60 * 200 + 196, corner = 0;
		int[] solid = GlassPicture.of(land, 200, 120, GlassLook.Ready.SOLID.look, GlassPicture.Colors.of(Theme.BASALT)), clear = GlassPicture.of(land, 200, 120, GlassLook.Ready.CLEAR.look, GlassPicture.Colors.of(Theme.BASALT));
		assertEquals(0xFFFFFFFF, clear[corner]);
		assertTrue((solid[corner] & 255) < 200, "Solid makes the game darker");
		assertTrue((solid[middle] & 255) <= (clear[middle] & 255));
	}

	@Test void renamedLooksKeepTheirPlace(@TempDir Path dir) throws Exception {
		PresetStore store = new PresetStore(dir.resolve("looks.json"));
		store.load();
		for (String name : List.of("a", "b", "c")) store.put(name, Setup.of("glass darkness=5"));
		store.rename("b", "x");
		store.rename("a", "c");
		store.load();
		assertEquals(List.of("a", "x", "c"), List.copyOf(store.all().keySet()));
	}

	private static void assertContrast(Theme theme, String what, int a, int b, double min) {
		double x = luminance(a) + 0.05;
		double y = luminance(b) + 0.05;
		double ratio = Math.max(x, y) / Math.min(x, y);
		assertTrue(ratio >= min, theme + " " + what + ": " + ratio);
	}

	private static double luminance(int c) {
		return 0.2126 * linear(c >> 16 & 255) + 0.7152 * linear(c >> 8 & 255) + 0.0722 * linear(c & 255);
	}

	private static double linear(int v) {
		double s = v / 255.0;
		return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
	}
}
