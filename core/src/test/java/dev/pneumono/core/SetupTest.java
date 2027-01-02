package dev.pneumono.core;

import dev.pneumono.core.HudPosition.Anchor;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.*;

class SetupTest {
	private static class Feature extends Module {
		final Setting.Num size = add(new Setting.Num("size", "Size", 5, 0, 10, 1));
		final Setting.Num smooth = add(new Setting.Num("smooth", "Smooth", 0.15, 0, 1, 0.05));
		final Setting.Choice<Anchor> side = add(new Setting.Choice<>("side", "Side", Anchor.CENTER));
		final Setting.Text name = add(new Setting.Text("name", "Name", "Player", 32));
		final Setting.Bool cards = add(new Setting.Bool("cards", "For this graphics card", false));

		Feature(String id) {
			super(id, "Feature " + id, "Does things", Category.VISUAL, false);
		}

		@Override
		protected boolean shared(Setting<?> setting) {
			return setting != cards;
		}
	}

	private static final class Alone extends Module {
		Alone() {
			super("shaders", "Shaders", "Decides what the next start loads", Category.VISUAL, false);
		}

		@Override
		public boolean shared() {
			return false;
		}
	}

	private final Feature zoom = new Feature("zoom"), other = new Feature("zoom");
	private final HudModule fps = new HudModule("fps", "FPS", "", true, Anchor.START, Anchor.START, 4, 4), otherFps = new HudModule("fps", "FPS", "", true, Anchor.START, Anchor.START, 9, 9);
	private final Alone shaders = new Alone(), otherShaders = new Alone();
	private final List<Module> mine = List.of(zoom, fps, shaders), friends = List.of(other, otherFps, otherShaders);

	/** A code with any content, as someone could make it by hand. */
	private static String code(byte[] text) {
		Deflater deflater = new Deflater(9, true);
		deflater.setDictionary(UsualSetup.TEXT);
		deflater.setInput(text);
		deflater.finish();
		byte[] packed = new byte[text.length + 100];
		int size = deflater.deflate(packed);
		CRC32 crc = new CRC32();
		crc.update(packed, 0, size);
		return "magma-1-" + Base64.getEncoder().withoutPadding().encodeToString(ByteBuffer.allocate(4 + size).putInt((int) crc.getValue()).put(packed, 0, size).array());
	}

	private static String code(String text) {
		return code(text.getBytes(StandardCharsets.UTF_8));
	}

	@Test void aFriendGetsTheSame() {
		zoom.enabled.set(true);
		zoom.size.set(8.0);
		zoom.smooth.set(0.3);
		zoom.side.set(Anchor.END);
		fps.enabled.set(false);
		fps.scale.set(1.25);
		fps.position.load(Anchor.END, Anchor.CENTER, -12, 340, true);
		Setup setup = Setup.parse(Setup.of(mine).code());
		assertEquals(Setup.of(mine), setup);
		assertEquals(List.of(), setup.changes(mine));
		assertEquals("[enabled Off On, size 5 8, smooth 0.15 0.30, side Center End, enabled On Off, scale 1.00 1.25, place auto EC.-12.340]",
				setup.changes(friends).stream().map(c -> (c.setting() == null ? "place" : c.setting().id) + " " + c.from() + " " + c.to()).toList().toString());
		assertTrue(setup.changes(friends).getFirst().isSwitch());
		Setup before = Setup.of(friends);
		setup.apply(friends);
		assertEquals(Setup.of(mine), Setup.of(friends));
		assertEquals(List.of(), setup.changes(friends));
		// Undo.
		before.apply(friends);
		assertEquals(before, Setup.of(friends));
		assertTrue(otherFps.position.isDefault());
		assertEquals(9, otherFps.position.dx());
	}

	/** They were the only ones before this, and players have some saved. */
	@Test void aCodeOfOnlyTheHudStillWorks() {
		fps.scale.set(1.35);
		fps.background.set(false);
		fps.position.load(Anchor.CENTER, Anchor.END, 30, -50, true);
		HudPreset hud = HudPreset.of(List.of(fps));
		Setup setup = Setup.parse(" " + hud.code() + "\n");
		assertTrue(setup.hudOnly());
		assertFalse(Setup.of(mine).hudOnly());
		assertEquals(hud, setup.hud(List.of(otherFps)));
		setup.apply(friends);
		assertEquals(Setup.of(List.of(fps)), Setup.of(List.of(otherFps)));
		assertFalse(otherFps.position.isDefault());
		// A box that was never moved goes where the client puts it, also if the code says where that was.
		Setup.parse(HudPreset.defaults(List.of(otherFps)).code()).apply(friends);
		assertTrue(otherFps.position.isDefault());
	}

	@Test void aPresetNamesOnlyWhatItIsAbout() {
		fps.scale.set(2.0);
		Setup setup = Setup.of("zoom enabled=1 size=7\nfps enabled=0\n");
		assertEquals(2, setup.hud(List.of(fps)).box("fps").scale() / 100);
		assertFalse(setup.hud(List.of(fps)).box("fps").on());
		assertEquals(3, setup.changes(mine).size());
		setup.apply(mine);
		assertEquals(List.of(), setup.changes(mine));
		assertEquals(2, fps.scale.get());
	}

	@Test void whatIsOnlyForThePlayerStaysThere() {
		zoom.name.set("My real name");
		zoom.cards.set(true);
		shaders.enabled.set(true);
		Setup setup = Setup.of(mine);
		assertFalse(setup.text().contains("real") || setup.text().contains("cards") || setup.text().contains("shaders"), setup.text());
		Setup.parse(code("zoom enabled=1 name=Someone cards=1\nshaders enabled=1\n")).apply(friends);
		assertTrue(other.on());
		assertEquals("Player", other.name.get());
		assertFalse(other.cards.get());
		assertFalse(otherShaders.on());
	}

	@Test void otherVersionsSkipWhatTheyDoNotKnow() {
		other.size.set(7.0);
		otherFps.enabled.set(false);
		Setup newer = Setup.parse(code("zoom enabled=1 from_2030=x.Y-z side=UPSIDE_DOWN\nhologram enabled=1 size=3\n"));
		assertEquals(1, newer.unknown(friends));
		assertEquals(1, newer.changes(friends).size());
		newer.apply(friends);
		assertTrue(other.on());
		assertEquals(7, other.size.get());
		assertEquals(Anchor.CENTER, other.side.get());
		assertFalse(otherFps.on());
	}

	@Test void valuesStayWithinTheirLimits() {
		Setup.parse(code("zoom enabled=2 size=999999999 smooth=-5\nfps scale=900 position=SS.99999.4 background=yes\n")).apply(friends);
		assertFalse(other.on());
		assertEquals(10, other.size.get());
		assertEquals(0, other.smooth.get());
		assertEquals(3, otherFps.scale.get());
		assertTrue(otherFps.position.isDefault());
		for (String no : List.of("NaN", "1e9", "Infinity", "0x10", "1.", ".5", "--1")) {
			Setup.parse(code("zoom size=" + no + "\n")).apply(friends);
			assertEquals(10, other.size.get(), no);
		}
	}

	@Test void aChatMayBreakItUp() {
		String code = Setup.of(mine).code();
		String sent = "```\n" + code.substring(0, 12) + "\n " + code.substring(12) + "\n```";
		assertEquals(Setup.of(mine), Setup.parse(sent));
		assertTrue(code.matches("magma-1-[A-Za-z0-9+/]+"), code);
	}

	private static void refused(String code, String why) {
		assertEquals(why, assertThrows(IllegalArgumentException.class, () -> Setup.parse(code)).getMessage());
	}

	@Test void badCodesAreRefused() {
		String damaged = "That code is damaged or cut off", code = Setup.of(mine).code();
		refused("", "There is no code to paste. Copy one first");
		refused("https://example.com", "There is no code to paste. Copy one first");
		refused("x".repeat(50_000_000), "There is no code to paste. Copy one first");
		refused("magma-2-" + code.substring(8), "That code needs a newer client");
		for (int i = 8; i < code.length(); i++) refused(code.substring(0, i), damaged);
		for (int i = 8; i < code.length() - 1; i++) refused(code.substring(0, i) + (code.charAt(i) == 'A' ? 'B' : 'A') + code.substring(i + 1), damaged);
		refused(code + "é", damaged);
		for (String text : List.of("../zoom enabled=1\n", "zoom enabled\n", "zoom enabled=\n", "zoom enabled=1 enabled=0\n", "zoom a=1\nzoom a=1\n", "zoom a=b/c\n", "zoom a=b\\c\n", "ZOOM a=1\n", "zoom  a=1\n", "zoom a=" + "1".repeat(41) + "\n")) refused(code(text), damaged);
		// Little that unpacks to a lot.
		refused(code(new byte[3_000_000]), damaged);
	}

	@Test void anythingAtAllIsSafe() {
		Random random = new Random(7);
		Setup before = Setup.of(mine);
		for (int i = 0; i < 20_000; i++) {
			byte[] bytes = new byte[4 + random.nextInt(60)];
			random.nextBytes(bytes);
			if (i % 2 == 0) {
				CRC32 crc = new CRC32();
				crc.update(bytes, 4, bytes.length - 4);
				ByteBuffer.wrap(bytes).putInt((int) crc.getValue());
			}
			try {
				Setup.parse("magma-1-" + Base64.getEncoder().encodeToString(bytes)).apply(mine);
			} catch (IllegalArgumentException e) {
				assertEquals("That code is damaged or cut off", e.getMessage());
			}
		}
		assertEquals(before, Setup.of(mine));
	}

	private static String usual() {
		return new String(UsualSetup.TEXT, StandardCharsets.UTF_8);
	}

	@Test void usualCodesAreShort() {
		String same = Setup.parse(code(usual())).code();
		assertTrue(same.length() < 90, same);
		String pvp = Setup.parse(code(usual().replace("cps enabled=0", "cps enabled=1").replace("keystrokes enabled=0 position=auto", "keystrokes enabled=1 position=SC.4.-20")
				.replace("clear_view enabled=0", "clear_view enabled=1").replace("fps enabled=1 position=auto", "fps enabled=1 position=ES.-4.4").replace("motion_blur enabled=0 strength=15", "motion_blur enabled=1 strength=30"))).code();
		assertTrue(pvp.length() < 250, pvp);
	}

	/** Codes that people have sent each other have to work forever. If this fails, put back what was changed in {@link UsualSetup}. */
	@Test void anOldCodeStillWorks() {
		Setup old = Setup.parse("magma-1-5MEUiEsbbc+MtmeQwm2YtmcMEREFTBSj7ZnR9sxoe2YYtWdcg/V0TfRMiG3SGI42adDcFuysZ6Kna2QwXJo1AA");
		assertEquals("SC.4.-20", old.features().get("keystrokes").get("position"));
		assertEquals("30", old.features().get("motion_blur").get("strength"));
		assertEquals(50, old.features().size());
	}
}
