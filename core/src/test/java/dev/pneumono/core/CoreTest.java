package dev.pneumono.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class CoreTest {
	static class Sample extends HudModule {
		final Setting.Num size = add(new Setting.Num("size", "Size", 5, 0, 10, 1));

		Sample() {
			super("sample", "Sample box", "shows things", false, HudPosition.Anchor.START, HudPosition.Anchor.START, 4, 4);
		}
	}

	@Test void numbersClampAndSnapAndRejectNan() {
		var n = new Setting.Num("n", "n", 1, 0.5, 3, 0.05);
		n.set(99.0);
		assertEquals(3, n.get());
		n.set(1.02);
		assertEquals(1.0, n.get(), 1e-9);
		n.set(Double.NaN);
		assertEquals(1, n.get());
	}

	@Test void configRoundTrips(@TempDir Path dir) throws Exception {
		Config config = new Config(dir.resolve("sub/c.json"));
		Sample a = new Sample();
		a.enabled.set(true);
		a.size.set(8.0);
		a.position.moveTo(900, 500, 1000, 600, 50, 20, 2, 2);
		config.save(List.of(a));
		config.save(List.of(a));
		Sample b = new Sample();
		assertEquals(List.of(), config.load(List.of(b)));
		assertTrue(b.on());
		assertEquals(8, b.size.asInt());
		assertEquals(900, b.position.x(1000, 50, 50));
		assertEquals(500, b.position.y(600, 20, 20));
	}

	@Test void theFileIsOnlyWrittenAfterAChange(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Sample s = new Sample();
		new Config(f).save(List.of(s));
		Config config = new Config(f);
		config.load(List.of(s));
		FileTime old = FileTime.fromMillis(1_000_000);
		Files.setLastModifiedTime(f, old);
		config.save(List.of(s));
		assertEquals(old, Files.getLastModifiedTime(f));
		s.size.set(8.0);
		config.save(List.of(s));
		assertNotEquals(old, Files.getLastModifiedTime(f));
		Files.delete(f);
		config.save(List.of(s));
		assertTrue(Files.readString(f).contains("8"));
	}

	/** A menu that is still open saves about once a second, but not while a slider moves. */
	@Test void anOpenMenuSavesWhatStaysTheSame(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Config config = new Config(f);
		Sample s = new Sample();
		for (double size = 6; size < 9; size++) {
			s.size.set(size);
			assertFalse(config.saveSettled(List.of(s)));
			assertFalse(Files.exists(f), "saved while the slider was moving");
		}
		assertTrue(config.saveSettled(List.of(s)));
		assertTrue(Files.readString(f).contains("8"));
		FileTime old = FileTime.fromMillis(1_000_000);
		Files.setLastModifiedTime(f, old);
		config.saveSettled(List.of(s));
		assertEquals(old, Files.getLastModifiedTime(f), "written again without a change");
	}

	/** Each try can hold up the game for a fifth of a second, so an open menu must not try the same again every second. */
	@Test void anOpenMenuTriesOnlyOnceToSaveWhatCannotBeSaved(@TempDir Path dir) throws Exception {
		Path f = Files.createDirectory(dir.resolve("c.json"));
		Files.writeString(f.resolve("full"), "");
		Config config = new Config(f);
		Sample s = new Sample();
		for (double size = 6; size < 8; size++) {
			s.size.set(size);
			assertFalse(config.saveSettled(List.of(s)));
			assertThrows(IOException.class, () -> config.saveSettled(List.of(s)));
			for (int i = 0; i < 3; i++) assertFalse(config.saveSettled(List.of(s)));
		}
		assertFalse(Files.exists(dir.resolve("c.json.tmp")), "a part of the file was left behind");
		assertThrows(IOException.class, () -> config.save(List.of(s)));
		Files.delete(f.resolve("full"));
		Files.delete(f);
		config.save(List.of(s));
		assertTrue(Files.readString(f).contains("7"));
	}

	@Test void aFolderThatCannotBeWrittenIsAProblemEachTime(@TempDir Path dir) throws Exception {
		Files.writeString(dir.resolve("file"), "");
		Config config = new Config(dir.resolve("file/c.json"));
		for (int i = 0; i < 2; i++) assertThrows(IOException.class, () -> config.save(List.of(new Sample())));
	}

	@Test void arrowKeysChangeEveryKindOfSetting() {
		Setting.Num number = new Setting.Num("n", "n", 1, 0.5, 3, 0.05);
		number.step(1);
		assertEquals(1.05, number.get());
		number.step(-1);
		assertTrue(number.isDefault());
		for (int i = 0; i < 100; i++) number.step(-1);
		assertEquals(0.5, number.get());
		Setting.Bool flag = new Setting.Bool("b", "b", true);
		flag.step(1);
		assertTrue(flag.get());
		flag.step(-1);
		assertFalse(flag.get());
		Setting.Choice<HudPosition.Anchor> choice = new Setting.Choice<>("c", "c", HudPosition.Anchor.START);
		choice.step(-1);
		assertEquals(HudPosition.Anchor.END, choice.get());
		choice.step(1);
		assertEquals(HudPosition.Anchor.START, choice.get());
	}

	@Test void oneBadValueDoesNotLoseTheOthers(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{\"sample\":{\"enabled\":\"yes\",\"size\":7,\"position\":{\"h\":\"SIDEWAYS\"}}}");
		Sample s = new Sample();
		assertEquals(2, new Config(f).load(List.of(s)).size());
		assertFalse(s.on());
		assertEquals(7, s.size.asInt());
	}

	@Test void onDemandModLoadsOnlyWhenAskedFor(@TempDir Path game) throws Exception {
		OnDemandMod mod = new OnDemandMod(game);
		String addMods = "elsewhere" + File.pathSeparator + "@" + OnDemandMod.LIST;
		assertFalse(mod.available(addMods), "there is no mod yet");
		Path folder = Files.createDirectories(game.resolve(OnDemandMod.FOLDER));
		Files.writeString(folder.resolve("shaders.jar"), "");
		assertTrue(mod.available(addMods));
		assertFalse(mod.available("elsewhere"));
		assertFalse(mod.available(null));
		Path list = game.resolve(OnDemandMod.LIST);
		mod.loadNext(true);
		assertEquals(List.of(OnDemandMod.FOLDER), Files.readAllLines(list));
		mod.loadNext(false);
		mod.loadNext(false);
		assertFalse(Files.exists(list));
	}

	@Test void onDemandModTakesThePlaceOfAnother(@TempDir Path game) throws Exception {
		OnDemandMod mod = new OnDemandMod(game);
		Path list = game.resolve(OnDemandMod.LIST);
		Files.writeString(Files.createDirectories(game.resolve(OnDemandMod.FOLDER)).resolve("shaders.jar"), "");
		Path renderer = Files.writeString(Files.createDirectories(game.resolve(OnDemandMod.OTHERWISE)).resolve("renderer.jar"), "");
		assertEquals(List.of(renderer), mod.jarsOtherwise());
		mod.loadNext(false);
		assertEquals(OnDemandMod.OTHERWISE, Files.readString(list));
		mod.loadNext(true);
		assertEquals(OnDemandMod.FOLDER, Files.readString(list));
		mod.loadNext(false);
		assertEquals(OnDemandMod.OTHERWISE, Files.readString(list));
	}

	private static HudModule coordinates() {
		return new HudModule("coordinates", "c", "c", false, HudPosition.Anchor.START, HudPosition.Anchor.START, 4, 55);
	}

	@Test void oldFileWithUntouchedDefaultsGetsTheNewOnes(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{\"coordinates\":{\"enabled\":true,\"scale\":1.0,\"background\":true,\"position\":{\"h\":\"START\",\"v\":\"START\",\"dx\":4,\"dy\":32}}}");
		HudModule c = coordinates();
		assertEquals(List.of(), new Config(f).load(List.of(c)));
		assertFalse(c.on());
		assertTrue(c.position.isDefault());
	}

	@Test void oldFileKeepsWhatThePlayerChanged(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{\"coordinates\":{\"enabled\":true,\"scale\":1.5,\"background\":false,\"position\":{\"h\":\"END\",\"v\":\"START\",\"dx\":-9,\"dy\":32}}}");
		HudModule c = coordinates();
		new Config(f).load(List.of(c));
		assertEquals(1.5, c.scale.get(), 1e-9);
		assertFalse(c.background.get());
		assertEquals(HudPosition.Anchor.END, c.position.h());
		assertEquals(-9, c.position.dx());
	}

	@Test void newFileKeepsAChoiceThatMatchesAnOldDefault(@TempDir Path dir) throws Exception {
		Config config = new Config(dir.resolve("c.json"));
		HudModule c = coordinates();
		c.enabled.set(true);
		c.position.load(HudPosition.Anchor.START, HudPosition.Anchor.START, 4, 32, true);
		for (int i = 0; i < 2; i++) {
			config.save(List.of(c));
			c = coordinates();
			config.load(List.of(c));
			assertTrue(c.on());
			assertEquals(32, c.position.dy());
		}
	}

	@Test void aBoxDroppedOnItsDefaultPlaceStaysThere(@TempDir Path dir) throws Exception {
		Config config = new Config(dir.resolve("c.json"));
		HudModule c = coordinates();
		c.position.moveTo(4, 55, 1000, 600, 50, 20, 4, 4);
		assertEquals(4, c.position.dx());
		assertFalse(c.position.isDefault(), "the player picked this place");
		Snapshot change = Snapshot.of(List.of(c), c.position::reset);
		assertTrue(c.position.isDefault());
		change.restore();
		assertFalse(c.position.isDefault());
		config.save(List.of(c));
		HudModule again = coordinates();
		config.load(List.of(again));
		assertFalse(again.position.isDefault());
	}

	/** The first test builds saved every value, so there it says nothing about what the player wants. */
	@Test void aDefaultPlaceInAnOldFileWasNotPicked(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{\"coordinates\":{\"position\":{\"h\":\"START\",\"v\":\"START\",\"dx\":4,\"dy\":55}}}");
		HudModule c = coordinates();
		new Config(f).load(List.of(c));
		assertTrue(c.position.isDefault());
	}

	/** Up to v6 there was a feature that held the sprint key. The newer ones have a toggle instead. */
	@Test void autoSprintBecomesTheSprintToggle(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		for (boolean on : new boolean[] {true, false}) {
			// v5 saved every value, v6 only what the player changed.
			for (String version : List.of("", "\"version\":2,")) {
				Files.writeString(f, "{" + version + "\"auto_sprint\":{\"enabled\":" + on + "}}");
				assertEquals(on, sprintToggle(f).on());
			}
		}
		Files.writeString(f, "{\"version\":2,\"auto_sprint\":{\"enabled\":true}}");
		Config config = new Config(f);
		Module toggle = new Module("sprint_toggle", "t", "t", Module.Category.GAMEPLAY, false);
		config.load(List.of(toggle));
		toggle.enabled.set(false);
		config.save(List.of(toggle));
		assertFalse(sprintToggle(f).on(), "the player turned it off again");
	}

	/** Who had low fire on keeps it, as high as it was, and gets nothing else with it. */
	@Test void lowFireMovesIntoClearView(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{\"version\":2,\"low_fire\":{\"enabled\":true,\"drop\":0.4}}");
		Config config = new Config(f);
		ClearViewSettings view = new ClearViewSettings();
		assertEquals(List.of(), config.load(List.of(view)));
		assertTrue(view.on());
		assertEquals(0.4, view.drop.get());
		assertFalse(view.noExplosions.get());
		assertEquals(100, view.totem.get());
		view.enabled.set(false);
		config.save(List.of(view));
		assertFalse(Files.readString(f).contains("low_fire"));
		view = new ClearViewSettings();
		new Config(f).load(List.of(view));
		assertFalse(view.on(), "the player turned it off again");
		assertEquals(0.4, view.drop.get());

		Files.writeString(f, "{\"version\":2,\"low_fire\":{\"drop\":0.4}}");
		view = new ClearViewSettings();
		new Config(f).load(List.of(view));
		assertFalse(view.on(), "low fire was off");
		assertTrue(view.noExplosions.get(), "who had it off gets all of it when they switch it on");
		assertEquals(0.4, view.drop.get());
	}

	/** The camera sound was too loud, so its slider got a gentler start. 50 is what 20 was. */
	@Test void aPickedLoudnessSoundsAsBefore(@TempDir Path dir) throws Exception {
		assertEquals(0.2, Loudness.strength(50), 1e-6);
		assertEquals(1, Loudness.strength(100), 1e-6);
		Path f = dir.resolve("c.json");
		for (int[] pair : new int[][] {{10, 35}, {20, 50}, {50, 75}, {90, 95}, {100, 100}}) {
			Files.writeString(f, "{\"version\":2,\"screenshots\":{\"volume\":" + pair[0] + ".0,\"seconds\":6.0}}");
			Module shots = new Module("screenshots", "s", "s", Module.Category.VISUAL, true);
			Setting.Num loudness = shots.add(new Setting.Num("loudness", "l", 50, 10, 100, Loudness.STEP));
			Config config = new Config(f);
			assertEquals(List.of(), config.load(List.of(shots)));
			assertEquals(pair[1], loudness.get());
			config.save(List.of(shots));
			String text = Files.readString(f);
			assertFalse(text.contains("volume"));
			assertTrue(text.contains("seconds"));
			new Config(f).load(List.of(shots));
			assertEquals(pair[1], loudness.get(), "only once");
		}
	}

	private static final class ClearViewSettings extends Module {
		private final Setting.Num drop = add(new Setting.Num("drop", "d", 0.25, 0.05, 0.5, 0.05));
		private final Setting.Bool noExplosions = add(new Setting.Bool("no_explosions", "n", true));
		private final Setting.Num totem = add(new Setting.Num("totem", "t", 50, 10, 100, 5));

		private ClearViewSettings() {
			super(Config.CLEAR_VIEW, "c", "c", Module.Category.VISUAL, false);
		}
	}

	private static Module sprintToggle(Path file) {
		Module toggle = new Module("sprint_toggle", "t", "t", Module.Category.GAMEPLAY, false);
		assertEquals(List.of(), new Config(file).load(List.of(toggle)));
		return toggle;
	}

	@Test void defaultsAreNotSaved(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		new Config(f).save(List.of(coordinates(), new Sample()));
		assertEquals("{\"version\":2}", Files.readString(f).replaceAll("\\s", ""));
	}

	@Test void oneSwitchCanBeReadBeforeTheModulesExist(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("config.json");
		assertFalse(EarlySwitch.turnedOff(file, "quick_start"));
		for (String on : List.of("{}", "{\"quick_start\":{}}", "{\"quick_start\":{\"enabled\":true}}", "{\"other\":{\"enabled\":false}}", "[]", "", "{", "{\"quick_start\":{\"enabled\":[]}}",
				"{\"quick_start\":{},\"other\":{\"enabled\":false}}", "{\"no_quick_start\":{\"enabled\":false}}", "{\"text\":\"\\\"quick_start\\\":{\\\"enabled\\\":false}\"}")) {
			Files.writeString(file, on);
			assertFalse(EarlySwitch.turnedOff(file, "quick_start"), on);
		}
		for (String off : List.of("{\"version\":2,\"quick_start\":{\"enabled\":false}}", "{ \"quick_start\" : {\r\n \"new\": 1, \"enabled\"\t: false } }")) {
			Files.writeString(file, off);
			assertTrue(EarlySwitch.turnedOff(file, "quick_start"), off);
		}
	}

	@Test void theSwitchIsFoundInASavedFile(@TempDir Path dir) throws Exception {
		Module quick = new Module("quick_start", "Quick start", "Starts sooner", Module.Category.PERFORMANCE, true), other = new Module("other", "Other", "Something else", Module.Category.PERFORMANCE, true);
		Path file = dir.resolve("config.json");
		Config config = new Config(file);
		for (boolean on : new boolean[] {true, false, true}) {
			quick.enabled.set(on);
			other.enabled.set(!on);
			config.save(List.of(other, quick));
			assertEquals(!on, EarlySwitch.turnedOff(file, "quick_start"), Files.readString(file));
		}
	}

	@Test void searchKnowsOtherWords() {
		Module light = new Module("light", "Fullbright", "Lights up caves", Module.Category.VISUAL, false);
		Module idle = new Module("idle", "Background FPS limit", "Frees up your PC", Module.Category.PERFORMANCE, false);
		Function<Module, String> words = m -> m == light ? "Fullbright night vision" : "Idle limit alt tab";
		assertEquals(List.of(light), Search.find(List.of(idle, light), "night", words));
		assertEquals(List.of(light), Search.find(List.of(idle, light), "vision night", words));
		assertEquals(List.of(idle), Search.find(List.of(idle, light), "idle", words));
		assertEquals(List.of(light), Search.find(List.of(idle, light), "caves", words));
		assertEquals(List.of(), Search.find(List.of(idle, light), "more night", words));
	}

	@Test void snapshotBringsEverythingBack() {
		HudModule c = coordinates();
		c.enabled.set(true);
		c.scale.set(1.5);
		c.position.load(HudPosition.Anchor.END, HudPosition.Anchor.START, -9, 7, true);
		Snapshot change = Snapshot.of(List.of(c), () -> {
			c.enabled.set(false);
			Snapshot.reset(c);
		});
		assertFalse(change.isEmpty());
		assertTrue(Snapshot.of(List.of(c), () -> Snapshot.reset(c)).isEmpty());
		assertEquals(1.0, c.scale.get());
		assertTrue(c.position.isDefault());
		change.restore();
		assertTrue(c.on());
		assertEquals(1.5, c.scale.get());
		assertEquals(HudPosition.Anchor.END, c.position.h());
		assertEquals(-9, c.position.dx());
	}

	@Test void undoKeepsWhatThePlayerPickedLater() {
		HudModule c = coordinates();
		c.enabled.set(true);
		c.scale.set(1.5);
		Snapshot change = Snapshot.of(List.of(c), () -> {
			c.enabled.set(false);
			Snapshot.reset(c);
		});
		c.scale.set(2.0);
		change.restore();
		assertTrue(c.on());
		assertEquals(2.0, c.scale.get());
	}

	@Test void searchIgnoresHyphensAndJoinsFields() {
		assertTrue(Search.matches("Auto-tune low-end mode", "auto tune"));
		assertTrue(Search.matches("Auto-tune low-end mode", "autotune"));
		assertTrue(Search.matches("Auto-tune low-end mode", "auto-tune"));
		assertTrue(Search.matches("Auto-tune low-end mode", "low end"));
		assertFalse(Search.matches("Auto-tune low-end mode", "tune up"));
		assertFalse(Search.matches("Auto-tune", "-"));
		Module effects = new Module("effects", "Potion timer", "Your active effects", Module.Category.HUD, false);
		assertEquals(List.of(effects), Search.find(List.of(effects), "potion effects", m -> ""));
		assertEquals(List.of(), Search.find(List.of(effects), "?", m -> ""));
	}

	@Test void sliderStepsDoNotDrift() {
		var smooth = new Setting.Num("smooth", "Smooth", 0.15, 0, 1, 0.05);
		smooth.set(0.15000000000000002);
		assertTrue(smooth.isDefault());
		smooth.setFraction(0.35);
		assertEquals(0.35, smooth.get());
	}

	@Test void uiScaleStaysInWholePixelsAndNeverGrows() {
		assertEquals(4 / 6f, UiScale.of(6, 2560, 1440));
		assertEquals(3 / 4f, UiScale.of(4, 1920, 1080));
		assertEquals(1, UiScale.of(2, 854, 480));
		assertEquals(1, UiScale.of(3, 2560, 1440));
		assertEquals(1, UiScale.of(1, 2560, 1440));
		assertEquals(6 / 9f, UiScale.of(9, 3840, 2160));
		assertEquals(640, UiScale.units(427, 4 / 6f), 1);
	}

	@Test void screensThatNeedMoreRoomAreDrawnSmaller() {
		assertEquals(1, UiScale.fitting(1, 427, 240, 320, 218));
		assertEquals(3 / 4f, UiScale.fitting(3 / 4f, 480, 270, 320, 218));
		for (int[] game : new int[][] {{892, 170}, {160, 120}, {200, 450}, {319, 217}}) {
			float scale = UiScale.fitting(1, game[0], game[1], 320, 218);
			assertTrue(scale < 1 && UiScale.units(game[0], scale) >= 320 && UiScale.units(game[1], scale) >= 218, game[0] + " by " + game[1]);
		}
	}

	@Test void unreadableConfigIsBackedUp(@TempDir Path dir) throws Exception {
		Path f = dir.resolve("c.json");
		Files.writeString(f, "{oops");
		assertEquals(1, new Config(f).load(List.of(new Sample())).size());
		assertEquals("{oops", Files.readString(dir.resolve("c.json.broken")));
	}

	@Test void hudStaysInItsCornerWhenTheWindowChanges() {
		var p = new HudPosition(HudPosition.Anchor.START, HudPosition.Anchor.START, 0, 0);
		p.moveTo(940, 570, 1000, 600, 50, 20, 2, 2);
		assertEquals(1990 - 50, p.x(2000, 50, 50));
		assertEquals(0, p.x(30, 50, 50));
		p.moveTo(474, 1, 1000, 600, 50, 20, 4, 4);
		assertEquals(HudPosition.Anchor.CENTER, p.h());
		assertEquals(975, p.x(2000, 50, 50));
		assertEquals(0, p.y(600, 20, 20));
	}

	@Test void draggingAlongAnEdgeKeepsTheUsualGap() {
		var p = new HudPosition(HudPosition.Anchor.START, HudPosition.Anchor.START, 4, 4);
		p.moveTo(60, 4, 1000, 600, 50, 20, 4, 4);
		assertEquals(60, p.dx());
		assertEquals(4, p.dy());
		p.moveTo(943, 0, 1000, 600, 50, 20, 4, 4);
		assertEquals(-4, p.dx());
		assertEquals(0, p.dy());
	}

	@Test void keyNamesAreShort() {
		assertEquals("W", KeyLabel.of("key.keyboard.w", "W"));
		assertEquals("\u2190", KeyLabel.of("key.keyboard.left", "Left Arrow"));
		assertEquals("K8", KeyLabel.of("key.keyboard.keypad.8", "Keypad 8"));
		// A mouse with many buttons also has a button 1.
		assertEquals("B10", KeyLabel.of("key.mouse.10", "Button 10"));
		assertEquals("Space", KeyLabel.of("key.keyboard.space", "Space"));
		assertEquals("", KeyLabel.of("key.keyboard.unknown", " "));
	}

	@Test void onePercentLowUsesTheSlowestFrames() {
		var s = new FrameStats(200);
		for (int i = 0; i < 198; i++) s.record(10_000_000);
		s.record(50_000_000);
		s.record(50_000_000);
		var r = s.summarize();
		assertEquals(20, r.onePercentLow(), 1e-6);
		assertEquals(200 / 2.08, r.averageFps(), 1e-6);
		assertEquals(50, r.worstFrameMs(), 1e-6);
		for (int i = 0; i < 200; i++) s.record(5_000_000);
		assertEquals(200, s.summarize().averageFps(), 1e-6);
	}

	@Test void clicksExpireAfterASecond() {
		var c = new ClickCounter();
		for (int i = 0; i < 300; i++) c.click(i);
		assertEquals(128, c.perSecond(300));
		c.click(900_000_000L);
		assertEquals(1, c.perSecond(1_500_000_000L));
		assertEquals(0, c.perSecond(1_900_000_000L));
	}

	@Test void smoothIsFrameRateIndependent() {
		Smooth a = new Smooth(1), b = new Smooth(1);
		a.update(4, 0.2, 1);
		b.update(4, 0.2, 1);
		for (int i = 1; i <= 100; i++) a.update(4, 0.2, 1 + i * 1_000_000L);
		b.update(4, 0.2, 1 + 100_000_000L);
		assertEquals(a.value(), b.value(), 1e-6);
		assertEquals(7, b.update(7, 0, 2));
	}

	@Test void searchPutsNamesBeforeDescriptions() {
		Module fps = new Module("fps", "FPS counter", "frames", Module.Category.HUD, true);
		Module zoom = new Module("zoom", "Zoom", "works at any fps", Module.Category.VISUAL, true);
		assertEquals(List.of(fps, zoom), Search.find(List.of(zoom, fps), "fps", m -> ""));
		assertEquals(List.of(zoom), Search.find(List.of(zoom, fps), "zm", m -> ""));
		assertEquals(List.of(), Search.find(List.of(zoom, fps), "xyz", m -> ""));
	}

	@Test void motionStepsAreEvenAtHighFps() {
		double worstBefore = 0, worstAfter = 0;
		long frame = 1_000_000_000L / 240;
		float before = 0, after = 0;
		for (int i = 0; i < 12; i++) {
			long nanos = i * frame;
			float vanilla = nanos / 1_000_000 / 50f;
			float exact = SubTick.add(vanilla, SubTick.lost(nanos, nanos / 1_000_000, 50));
			if (i > 0) {
				worstBefore = Math.max(worstBefore, Math.abs((vanilla - before) * 50e6 - frame) / frame);
				worstAfter = Math.max(worstAfter, Math.abs((exact - after) * 50e6 - frame) / frame);
			}
			before = vanilla;
			after = exact;
		}
		assertTrue(worstBefore > 0.15, "vanilla steps differ by " + worstBefore);
		assertTrue(worstAfter < 0.001, "exact steps differ by " + worstAfter);
	}

	@Test void motionNeverReachesTheNextTick() {
		assertTrue(SubTick.add(0.98f, SubTick.lost(999_999, 0, 50)) < 1);
		assertTrue(SubTick.add(0.5f, SubTick.lost(999_999, 0, 1)) < 1);
		assertEquals(1, SubTick.add(1, 0.01f));
		assertEquals(0, SubTick.lost(4_000_000, 5, 50));
	}

	@Test void framePacerKeepsTheRhythm() {
		var p = new FramePacer();
		long period = 1_000_000_000L / 100;
		assertEquals(1_000, p.begin(1_000, 100));
		p.end();
		for (int i = 1; i < 50; i++) {
			long target = 1_000 + i * period;
			// Each frame is done at a different time, and the wait ends slightly late.
			assertEquals(target, p.begin(target - period + 1_000_000 + i * 10_000, 100));
			p.end();
		}
		assertEquals(5_000_000_000L, p.begin(5_000_000_000L, 100), "a long hitch must not cause a burst of frames");
	}

	@Test void framePacerLearnsHowLateSleepIs() {
		var p = new FramePacer();
		p.begin(1, 100);
		p.end();
		p.begin(2, 100);
		long trusting = p.sleepTime(2);
		for (int i = 0; i < 100; i++) p.slept(5_000_000, 6_000_000);
		assertEquals(1_000_000, trusting - p.sleepTime(2), 1_000);
		for (int i = 0; i < 100; i++) p.slept(5_000_000, 1_000);
		assertEquals(1_000_000, trusting - p.sleepTime(2), 1_000);
		assertEquals(0, p.sleepTime(10_000_000));
	}

	@Test
	void fogEndsWhereAsked() {
		assertEquals(96, FogRange.end(1024, 192, 50, false), 0.01);
		assertEquals(48, FogRange.end(96, 192, 50, false), 0.01);
		assertEquals(24, FogRange.start(0, 1024, 96, 25, false), 0.01);
	}

	@Test
	void fogIsOnlyThinnerWhenAllowed() {
		assertEquals(96, FogRange.end(96, 192, 300, false), 0.01);
		assertEquals(288, FogRange.end(96, 192, 300, true), 0.01);
		assertEquals(18.6, FogRange.start(10, 96, 96, 90, false), 0.01);
		assertEquals(86.4, FogRange.start(10, 96, 96, 90, true), 0.01);
	}

	@Test
	void blurLastsEquallyLongAtAnyFrameRate() {
		assertEquals(0.5, BlurMath.keep(0.5, 1 / 60.0), 1e-6);
		assertEquals(0.5, Math.pow(BlurMath.keep(0.5, 1 / 240.0), 4), 1e-6);
		assertEquals(0, BlurMath.keep(0.9, 1));
		assertEquals(0, BlurMath.keep(0.9, 0));
	}

	/** The game would show these backwards in Arabic or Hebrew. */
	@Test
	void numbersKeepTheirOrderInEveryLanguage() {
		assertTrue(LeftToRight.is("-20 64 10"));
		assertTrue(LeftToRight.is("["));
		assertTrue(LeftToRight.is("120 FPS (90 low)"));
		assertFalse(LeftToRight.is("\u0633\u0631\u0639\u0629 2  1:30"), "Arabic words need the game's own order");
		assertFalse(LeftToRight.is("\u05de\u05d4\u05d9\u05e8\u05d5\u05ea 2"), "Hebrew words need the game's own order");
		assertFalse(LeftToRight.is("\u00a7cRed"), "color codes need the game's own way of drawing");
	}
}
