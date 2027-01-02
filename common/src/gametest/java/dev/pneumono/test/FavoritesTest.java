package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

/** The first start of a new install, and the page with what nearly everyone changes. */
public final class FavoritesTest implements FabricClientGameTest {
	/** Every row, in the order of the page. */
	private static final List<String> ROWS = Stream.of("Max FPS", "FOV", "FOV effects", "Damage tilt", "Sensitivity", "Music", "VSync", "View bobbing", "Toggle sprint",
			"GUI scale", "Particles", "Key binds", "Resource packs", "FPS", "Ping", "No fog", "Fullbright", "Zoom key", "Coords", "Armor", "Potion timer", "Saturation",
			"Keystrokes", "CPS", "Crosshair", "Clear view", "Block outline").filter(name -> !name.equals("Saturation") || Modules.SATURATION.hasTile()).filter(name -> !name.equals("Armor") || Modules.ARMOR.hasTile()).filter(name -> !name.equals("Potion timer") || PackMods.EFFECTS.hasTile()).toList();
	private static final List<String> TITLES = List.of("Minecraft", "Client mods");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) {
			m.enabled.reset();
			m.settings().forEach(Setting::reset);
		}
		try {
			context.runOnClient(FavoritesTest::noNarratorScreen);
			check(PneumonoClient.ZOOM_KEY.getDefaultKey().equals(InputConstants.UNKNOWN), "the zoom starts out with a key");
			context.setScreen(() -> MenuScreen.welcome(null));
			for (int[] size : new int[][] {{640, 480}, {1920, 1080}, {2560, 1440}, {854, 480}}) {
				context.getInput().resizeWindow(size[0], size[1]);
				context.getInput().setCursorPos(0, 0);
				context.waitTicks(5);
				context.takeScreenshot("favorites-first-start-" + size[0] + "x" + size[1]);
				context.getInput().setCursorPos(size[0] / 2.0, size[1] / 2.0);
				everyRow(context, size[0] + "x" + size[1]);
			}
			context.getInput().resizeWindow(1920, 1080);
			context.waitTicks(3);
			for (Theme theme : new Theme[] {Theme.PUMICE, Theme.SULFUR}) {
				Modules.LOOK.theme.set(theme);
				context.waitTick();
				context.takeScreenshot("favorites-theme-" + theme.name().toLowerCase());
			}
			Modules.LOOK.theme.reset();
			minecraft(context);
			links(context);
			mods(context);
			zoomKey(context);
			keyboard(context);
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				context.waitTicks(100);
				context.takeScreenshot("favorites-new-player");
				context.getInput().pressKey(PneumonoClient.MENU_KEY);
				context.waitForScreen(MenuScreen.class);
				context.clickScreenButton("Quick access");
				context.waitTicks(3);
				context.takeScreenshot("favorites-in-world");
				context.setScreen(() -> null);
				fog(context, world);
				thickFog();
			}
		} finally {
			context.setScreen(() -> null);
			context.getInput().resizeWindow(854, 480);
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				m.settings().forEach(Setting::reset);
			}
		}
	}

	/** Asks the game which screens it would show before the title screen on a new install. */
	private static void noNarratorScreen(Minecraft mc) {
		boolean before = mc.options.onboardAccessibility;
		mc.options.onboardAccessibility = true;
		try {
			// 26.4.1 has it in another class.
			Object owner = Stream.of(mc, mc.gui).filter(o -> Stream.of(o.getClass().getDeclaredMethods()).anyMatch(m -> m.getName().equals("addInitialScreens"))).findFirst().orElseThrow();
			Method add = owner.getClass().getDeclaredMethod("addInitialScreens", List.class);
			add.setAccessible(true);
			List<Function<Runnable, Screen>> screens = new ArrayList<>();
			check(!(boolean) add.invoke(owner, screens) && screens.isEmpty(), "a new install starts with " + screens.size() + " screens before the title screen");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		} finally {
			mc.options.onboardAccessibility = before;
		}
	}

	private static void everyRow(ClientGameTestContext context, String at) {
		List<String> seen = new ArrayList<>();
		for (int i = 0; i < 40; i++) {
			seen.addAll(texts(context));
			context.getInput().scroll(-1);
			context.waitTick();
		}
		check(seen.containsAll(ROWS), "not every row can be seen at " + at + ", only " + seen.stream().distinct().toList());
		check(seen.containsAll(TITLES), "not every column has its title at " + at + ", only " + seen.stream().distinct().toList());
		context.takeScreenshot("favorites-end-" + at);
		context.getInput().scroll(40);
		for (int i = 0; i < 40; i++) context.getInput().scroll(1);
		context.waitTick();
	}

	private static List<String> texts(ClientGameTestContext context) {
		return context.computeOnClient(mc -> Drawn.onScreen().stream().map(Drawn.Text::text).toList());
	}

	private static void minecraft(ClientGameTestContext context) {
		var o = context.computeOnClient(mc -> mc.options);
		List<Supplier<Object>> values = List.of(() -> o.guiScale().get(), () -> o.framerateLimit().get(), () -> o.enableVsync().get(), () -> o.fov().get(), () -> o.bobView().get(),
				() -> o.fovEffectScale().get(), () -> o.damageTiltStrength().get(), () -> o.sensitivity().get(), () -> o.particles().get(), () -> o.getSoundSourceOptionInstance(SoundSource.MUSIC).get());
		List<Object> before = values.stream().map(Supplier::get).toList();
		context.runOnClient(mc -> {
			o.guiScale().set(0);
			o.framerateLimit().set(120);
		});
		// From the right end of the row: over the left end of a slider or arrow, or on a switch.
		click(context, "GUI scale", 82);
		check(o.guiScale().get() == context.<Integer, RuntimeException>computeOnClient(mc -> mc.getWindow().calculateScale(0, mc.isEnforceUnicode())), "left of Auto comes the biggest GUI scale, and not " + o.guiScale().get());
		check(context.computeOnClient(mc -> mc.getWindow().getGuiScale()) == o.guiScale().get(), "the game does not use the new GUI scale");
		click(context, "GUI scale", 10);
		check(o.guiScale().get() == 0, "right of the biggest GUI scale comes Auto, and not " + o.guiScale().get());
		click(context, "Max FPS", 42);
		check(o.framerateLimit().get() == 260, "the right end of Max FPS is " + o.framerateLimit().get());
		check(texts(context).contains("No limit"), "the right end of Max FPS does not say No limit");
		click(context, "FOV", 89);
		check(o.fov().get() == 30, "the left end of the FOV is " + o.fov().get());
		click(context, "FOV effects", 89);
		click(context, "Damage tilt", 89);
		click(context, "Music", 89);
		check(o.fovEffectScale().get() == 0 && o.damageTiltStrength().get() == 0 && o.getSoundSourceOptionInstance(SoundSource.MUSIC).get() == 0, "the left end of a slider is not off");
		click(context, "Sensitivity", 42);
		check(o.sensitivity().get() == 1, "the right end of the sensitivity is " + o.sensitivity().get());
		click(context, "VSync", 15);
		click(context, "View bobbing", 15);
		check(!o.enableVsync().get().equals(before.get(2)) && !o.bobView().get().equals(before.get(4)), "a click on a switch did nothing");
		click(context, "Particles", 10);
		check(o.particles().get() != before.get(8), "a click on the particles did nothing");
		click(context, "Toggle sprint", 15);
		context.waitTicks(2);
		check(o.toggleSprint().get(), "Toggle sprint did not change Minecraft's own option");
		context.takeScreenshot("favorites-changed");
		context.runOnClient(mc -> {
			o.guiScale().set((Integer) before.get(0));
			o.framerateLimit().set((Integer) before.get(1));
			o.enableVsync().set((Boolean) before.get(2));
			o.fov().set((Integer) before.get(3));
			o.bobView().set((Boolean) before.get(4));
			o.fovEffectScale().set((Double) before.get(5));
			o.damageTiltStrength().set((Double) before.get(6));
			o.sensitivity().set((Double) before.get(7));
			o.particles().set((ParticleStatus) before.get(8));
			o.getSoundSourceOptionInstance(SoundSource.MUSIC).set((Double) before.get(9));
			o.toggleSprint().set(false);
		});
		context.waitTicks(3);
	}

	/** Both come back to this page. */
	private static void links(ClientGameTestContext context) {
		click(context, "Key binds", 40);
		context.waitForScreen(KeyBindsScreen.class);
		context.takeScreenshot("favorites-key-binds");
		context.getInput().scroll(-1000);
		context.waitTick();
		context.takeScreenshot("favorites-key-binds-end");
		keyGroups(context);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(MenuScreen.class);
		MenuTest.settle(context);
		click(context, "Resource packs", 40);
		context.waitForScreen(PackSelectionScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(MenuScreen.class);
		// The game loads its packs again if the list is another one than the saved one.
		context.waitFor(mc -> !Game.loading(), 1200);
		MenuTest.settle(context);
		check(texts(context).contains("Zoom key"), "the resource packs do not come back to the favorites");
	}

	/** The keys of a mod that never told the game about their group belong at the end, and not before Movement. */
	private static void keyGroups(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			// Not in the game's list of keys, because every key there has to stay the same for the other tests.
			KeyMapping[] keys = Arrays.copyOf(mc.options.keyMappings, mc.options.keyMappings.length + 1);
			KeyMapping stray = keys[keys.length - 1] = stray();
			Arrays.sort(keys);
			check(keys[0].getCategory() == KeyMapping.Category.MOVEMENT, "the first keys are those of " + keys[0].getCategory().id());
			check(Stream.of(keys).skip(Stream.of(keys).takeWhile(k -> k != stray).count()).noneMatch(k -> k.getCategory() == KeyMapping.Category.MISC || k.getCategory() == KeyMapping.Category.DEBUG || k == PneumonoClient.MENU_KEY),
					"a group that the game does not know comes before one that it knows");
		});
	}

	private static KeyMapping stray() {
		return new KeyMapping("key.othermod.stray", InputConstants.UNKNOWN.getValue(), new KeyMapping.Category(Identifier.fromNamespaceAndPath("othermod", "stray")));
	}

	private static void mods(ClientGameTestContext context) {
		Module cps = Modules.HUD.stream().filter(m -> m.id.equals("cps")).findFirst().orElseThrow();
		click(context, "CPS", 15);
		check(cps.on(), "a click on a switch did not switch the feature on");
		click(context, "CPS", 15);
		check(!cps.on(), "a second click on a switch did not switch the feature off");
		if (Modules.SATURATION.hasTile()) {
			boolean before = Modules.SATURATION.on();
			click(context, "Saturation", 36);
			check(Modules.SATURATION.on() != before && texts(context).contains("Zoom key"), "a click where other rows have dots does not switch a feature without settings");
			click(context, "Saturation", 15);
		}
		click(context, "Toggle sprint", 36);
		check(texts(context).contains("Always sprint, without pressing the key"), "the dots do not open the settings of Toggle sprint");
		context.takeScreenshot("favorites-toggle-sprint");
		MenuTest.settle(context);
		context.clickScreenButton("< Back");
		MenuTest.settle(context);
		check(texts(context).contains("Zoom key"), "the settings of a feature do not go back to the favorites");
	}

	private static void zoomKey(ClientGameTestContext context) {
		bindNothing(context);
		check(texts(context).contains("Not set"), "without a key, the zoom does not say Not set");
		click(context, "Zoom key", 40);
		context.takeScreenshot("favorites-zoom-key");
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitTicks(2);
		check(PneumonoClient.ZOOM_KEY.isUnbound() && context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "the key of the menu became the key of the zoom as well, or closed the menu");
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(2);
		check(PneumonoClient.ZOOM_KEY.saveString().equals("key.keyboard.v"), "after pressing V, the zoom is on " + PneumonoClient.ZOOM_KEY.saveString());
		check(texts(context).contains("Zoom key"), "the key for the zoom searched as well");
		click(context, "Zoom key", 40);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_4);
		context.waitTicks(2);
		check(PneumonoClient.ZOOM_KEY.saveString().equals("key.mouse.4"), "after pressing a mouse button, the zoom is on " + PneumonoClient.ZOOM_KEY.saveString());
		click(context, "Zoom key", 40);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		check(PneumonoClient.ZOOM_KEY.isUnbound() && context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "Escape does not take the key away, or closes the menu");
		// The page searches when something is typed, and comes back without it.
		context.getInput().typeChars("clock");
		context.waitTick();
		check(!texts(context).contains("Zoom key") && texts(context).contains("Clock"), "typing on the favorites does not search");
		context.clickScreenButton("Quick access");
		context.waitTick();
		check(texts(context).contains("Zoom key"), "the favorites do not come back after a search");
	}

	private static void bindNothing(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			PneumonoClient.ZOOM_KEY.setKey(InputConstants.UNKNOWN);
			KeyMapping.resetMapping();
		});
		context.waitTick();
	}

	/** In the launcher's small window, where not every row has room. */
	private static void keyboard(ClientGameTestContext context) {
		context.getInput().resizeWindow(854, 480);
		context.setScreen(() -> new MenuScreen(null));
		context.waitTicks(3);
		context.clickScreenButton("Quick access");
		List<String> found = new ArrayList<>();
		for (int i = 0; i < 45; i++) {
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTick();
			String at = KeyboardTest.focused(context);
			found.add(at.contains(": ") ? at.substring(0, at.indexOf(": ")) : at);
			if (!at.startsWith("Music")) continue;
			check(texts(context).contains("Music"), "Tab goes to a row that is not scrolled into view");
			double before = context.computeOnClient(mc -> mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).get());
			context.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.5));
			context.getInput().pressKey(InputConstants.KEY_LEFT);
			context.waitTick();
			double after = context.computeOnClient(mc -> mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).get());
			check(Math.abs(after - 0.49) < 1e-6, "the left key moved the music from 0.5 to " + after);
			context.takeScreenshot("favorites-keyboard");
			context.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(before));
		}
		check(found.stream().filter(ROWS::contains).distinct().toList().equals(ROWS), "Tab does not get to every row in their order, but to " + found);
		check(found.contains("Done"), "Tab does not get to Done");
		context.setScreen(() -> null);
		context.getInput().resizeWindow(1920, 1080);
	}

	/** Land that the fog hides has to show without it, in the open and in the Nether. */
	private static void fog(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("time set noon");
		for (String place : List.of("overworld", "the_nether")) {
			world.getServer().runCommand("execute in " + place + " run tp @a 0.5 " + (place.equals("overworld") ? -55 : 100) + " 0.5 0 5");
			context.waitTicks(40);
			context.waitFor(mc -> Game.screen() == null, 1200);
			context.waitTicks(100);
			BufferedImage clear = Pictures.take(context, "favorites-no-fog-" + place);
			Modules.NO_FOG.enabled.set(false);
			context.waitTicks(5);
			BufferedImage foggy = Pictures.take(context, "favorites-fog-" + place);
			Modules.NO_FOG.enabled.set(true);
			if (place.equals("overworld")) boss(context, world);
			int other = Pictures.differences(clear, foggy);
			check(other > 2000, "No fog changes nothing in " + place + ", only " + other + " dots");
		}
	}

	/** The dragon's fog. Nothing else in the game makes any. */
	private static void boss(ClientGameTestContext context, TestSingleplayerContext world) {
		boolean before = Modules.NO_FOG.thick.get();
		Modules.NO_FOG.thick.set(true);
		ServerBossEvent bar = world.getServer().computeOnServer(s -> {
			ServerBossEvent event = bossBar();
			event.setCreateWorldFog(true);
			event.addPlayer(s.getPlayerList().getPlayers().getFirst());
			return event;
		});
		context.waitTicks(10);
		check(context.computeOnClient(mc -> Game.bossFog()), "there is no boss fog, so this tests nothing");
		BufferedImage without = Pictures.take(context, "favorites-boss-without-fog");
		Modules.NO_FOG.enabled.set(false);
		context.waitTicks(5);
		BufferedImage with = Pictures.take(context, "favorites-boss-with-fog");
		Modules.NO_FOG.enabled.set(true);
		Modules.NO_FOG.thick.set(before);
		world.getServer().runOnServer(s -> bar.removeAllPlayers());
		context.waitTicks(10);
		BufferedImage clear = Pictures.take(context, "favorites-boss-gone");
		// Only the land: the game also stops drawing the sky for such a boss, with or without fog.
		int pixels = clear.getWidth() * clear.getHeight() / 2;
		check(Pictures.differences(land(clear), land(without)) < pixels / 100, "without its fog, a boss still changes the land");
		check(Pictures.differences(land(clear), land(with)) > pixels / 10, "boss fog changes nothing, so this tests nothing");
	}

	private static BufferedImage land(BufferedImage picture) {
		return picture.getSubimage(0, picture.getHeight() / 2, picture.getWidth(), picture.getHeight() / 2);
	}

	/** 26.4.1 also wants an id. */
	private static ServerBossEvent bossBar() {
		try {
			var make = ServerBossEvent.class.getConstructors()[0];
			List<Object> values = new ArrayList<>(List.of(Component.literal("Boss"), BossEvent.BossBarColor.PINK, BossEvent.BossBarOverlay.PROGRESS));
			if (make.getParameterCount() == 4) values.addFirst(UUID.randomUUID());
			return (ServerBossEvent) make.newInstance(values.toArray());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Next to Sodium, which leaves out the land behind fog, that is a setting. */
	private static void thickFog() {
		boolean before = Modules.NO_FOG.thick.get();
		for (boolean thick : new boolean[] {false, true}) for (int end : new int[] {96, 1024}) {
			Modules.NO_FOG.thick.set(thick);
			FogData fog = new FogData();
			fog.environmentalStart = 10;
			fog.environmentalEnd = end;
			Modules.NO_FOG.apply(fog, 256);
			check(fog.environmentalEnd > 1024 == (thick || end == 1024), "with thick fog " + (thick ? "off" : "on") + ", fog of " + end + " blocks ends at " + fog.environmentalEnd);
		}
		Modules.NO_FOG.thick.set(before);
	}

	/** Clicks this far from the right end of a row. */
	private static void click(ClientGameTestContext context, String row, int fromRight) {
		double[] at = context.computeOnClient(mc -> {
			var stop = Game.screen().children().stream().filter(w -> !(w instanceof Button) && !(w instanceof EditBox) && w instanceof AbstractWidget).map(AbstractWidget.class::cast)
					.filter(w -> KeyboardTest.says(w).startsWith(row + ": ")).findFirst().orElseThrow(() -> new AssertionError("no row " + row));
			double scale = (double) mc.getWindow().getGuiScale() * Game.uiScale();
			return new double[] {(stop.getRight() - fromRight) * scale, (stop.getY() + 7) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
