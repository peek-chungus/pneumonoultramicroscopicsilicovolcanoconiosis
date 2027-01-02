package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.text2speech.Narrator;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.Presets;
import dev.pneumono.client.gui.FogEditorScreen;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.PresetScreen;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.NarratorStatus;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

import javax.imageio.ImageIO;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Features next to what a player can change in the game's own menus. Nearly all other tests run with the game as it comes. */
public final class OptionsTest implements FabricClientGameTest {
	private static final HudItem COORDINATES = item("coordinates");
	private final List<String> problems = new ArrayList<>();
	private final List<String> said = new CopyOnWriteArrayList<>();

	private static HudItem item(String id) {
		return Modules.HUD.stream().filter(item -> item.id.equals(id)).findFirst().orElseThrow();
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		ZoomKey.onC(context);
		int width = context.computeOnClient(mc -> mc.getWindow().getScreenWidth());
		int height = context.computeOnClient(mc -> mc.getWindow().getScreenHeight());
		int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
		for (Module m : Modules.ALL) m.enabled.set(false);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			for (String command : List.of("time set noon", "gamemode creative @a", "fill -5 99 -5 5 106 5 stone", "fill -2 100 -2 2 104 2 air", "tp @a -1.5 100 1.5 0 60")) {
				world.getServer().runCommand(command);
			}
			context.waitTicks(40);
			Chunks.waitFor(world);
			debugLines(context);
			zoomScroll(context);
			zoomEverywhere(context, world);
			toggles(context);
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(mc -> mc.options.guiScale().set(0));
			narrator(context);
			keyboard(context);
			rightToLeft(context, world);
		} finally {
			context.getInput().resizeWindow(width, height);
			context.runOnClient(mc -> mc.options.guiScale().set(scale));
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				m.settings().forEach(Setting::reset);
			}
		}
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	/** F3 + B and F3 + G draw lines in the world, and the player can keep single F3 lines. Only the whole F3 screen needs the HUD's place. */
	private void debugLines(ClientGameTestContext context) {
		COORDINATES.enabled.set(true);
		context.waitTicks(10);
		BitSet hud = text(context, "options-hud", COORDINATES);
		check(!hud.isEmpty(), "the coordinates box is not on the screen, so this tests nothing");
		for (var key : List.<Function<Options, KeyMapping>>of(o -> o.keyDebugShowHitboxes, o -> o.keyDebugShowChunkBorders)) {
			String name = context.computeOnClient(mc -> key.apply(mc.options).getName().substring("key.debug.".length()));
			debugKey(context, key);
			check(text(context, "options-" + name, COORDINATES).equals(hud), "the HUD is gone while the game shows this in the world: " + name);
			debugKey(context, key);
		}
		context.getInput().pressKey(o -> o.keyDebugOverlay);
		context.waitTicks(5);
		// The F3 screen has white text there too, but not the same.
		BitSet f3 = text(context, "options-f3", COORDINATES);
		f3.and(hud);
		check(f3.cardinality() < hud.cardinality() / 2, "the HUD is drawn over the F3 screen");
		context.getInput().pressKey(o -> o.keyDebugOverlay);
		context.waitTicks(5);
		check(text(context, "options-f3-closed", COORDINATES).equals(hud), "the HUD did not come back after the F3 screen");
		COORDINATES.enabled.set(false);
	}

	private static void debugKey(ClientGameTestContext context, Function<Options, KeyMapping> key) {
		context.getInput().holdKey(o -> o.keyDebugModifier);
		context.waitTick();
		context.getInput().pressKey(key);
		context.getInput().releaseKey(o -> o.keyDebugModifier);
		context.waitTicks(5);
	}

	/** A touchpad sends many small steps, and Shift turns the wheel sideways on a Mac. The game understands both, and has two options for them. */
	private void zoomScroll(ClientGameTestContext context) {
		Modules.ZOOM.enabled.set(true);
		Modules.ZOOM.smooth.set(0.0);
		context.waitTicks(20);
		double notch = closer(context, input -> input.scroll(1));
		check(notch > 1.05, "scrolling while zooming does nothing: " + notch);
		double small = closer(context, input -> {
			for (int i = 0; i < 10; i++) input.scroll(0.1);
		});
		check(near(small, notch), "ten steps of a touchpad that make up one notch of a wheel zoom " + small + " times closer, and the notch " + notch + " times");

		int slot = context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
		double sideways = closer(context, input -> input.scroll(-1, 0));
		int slotAfter = context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
		check(slotAfter == slot && near(sideways, notch), "scrolling sideways while zooming, as Shift and the wheel do on a Mac, zoomed " + sideways + " times closer and went from slot " + slot + " to " + slotAfter);

		context.runOnClient(mc -> mc.options.mouseWheelSensitivity().set(2.0));
		double fast = closer(context, input -> input.scroll(1));
		context.runOnClient(mc -> mc.options.mouseWheelSensitivity().set(1.0));
		check(near(fast, notch * notch), "with Scroll Sensitivity at 2, one notch zooms " + fast + " times closer, and at 1 " + notch + " times");

		context.runOnClient(mc -> mc.options.discreteMouseScroll().set(true));
		double discrete = closer(context, input -> input.scroll(0.3));
		context.runOnClient(mc -> mc.options.discreteMouseScroll().set(false));
		check(near(discrete, notch), "with Discrete Scrolling, a small step zooms " + discrete + " times closer, and a notch " + notch + " times");
		Modules.ZOOM.enabled.set(false);
	}

	/** How much closer the view gets by doing this while the zoom key is held. */
	private static double closer(ClientGameTestContext context, Consumer<TestInput> scroll) {
		context.getInput().holdKey(PneumonoClient.ZOOM_KEY);
		context.waitTicks(3);
		float before = context.computeOnClient(mc -> Game.fov());
		scroll.accept(context.getInput());
		context.waitTicks(3);
		float after = context.computeOnClient(mc -> Game.fov());
		context.getInput().releaseKey(PneumonoClient.ZOOM_KEY);
		context.waitTicks(3);
		return before / after;
	}

	/** The zoom amount is the same whatever else changes the view, and nothing of it stays. */
	private void zoomEverywhere(ClientGameTestContext context, TestSingleplayerContext world) {
		Modules.ZOOM.enabled.set(true);
		Modules.ZOOM.smooth.set(0.0);
		for (double effects : new double[] {1, 0}) {
			context.runOnClient(mc -> mc.options.fovEffectScale().set(effects));
			String at = " with FOV effects at " + effects;
			fourTimes(context, "standing" + at);
			world.getServer().runCommand("effect give @a speed 100 9 true");
			fourTimes(context, "speed 10" + at);
			world.getServer().runCommand("effect clear @a");
			world.getServer().runCommand("effect give @a slowness 100 3 true");
			fourTimes(context, "slowness 4" + at);
			world.getServer().runCommand("effect clear @a");
			world.getServer().runCommand("fill -2 100 -2 2 104 2 water");
			fourTimes(context, "under water" + at);
			world.getServer().runCommand("fill -2 100 -2 2 104 2 air");
			world.getServer().runCommand("item replace entity @a weapon.mainhand with spyglass");
			context.waitTicks(5);
			context.getInput().holdKey(o -> o.keyUse);
			fourTimes(context, "with a spyglass" + at);
			context.getInput().releaseKey(o -> o.keyUse);
			world.getServer().runCommand("item replace entity @a weapon.mainhand with air");
		}
		context.runOnClient(mc -> mc.options.fovEffectScale().set(1.0));
		for (CameraType camera : CameraType.values()) {
			context.runOnClient(mc -> mc.options.setCameraType(camera));
			fourTimes(context, camera.name());
		}
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		world.getServer().runCommand("summon pig 0.5 100 0.5 {NoAI:1b,Tags:[\"seen\"]}");
		world.getServer().runCommand("ride @p mount @e[tag=seen,limit=1]");
		fourTimes(context, "riding");
		world.getServer().runCommand("ride @p dismount");
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("spectate @e[tag=seen,limit=1] @p");
		context.waitTicks(10);
		check(context.computeOnClient(mc -> mc.getCameraEntity() != mc.player), "not spectating the pig, so this tests nothing");
		fourTimes(context, "spectating a mob");
		world.getServer().runCommand("execute as @p run spectate");
		world.getServer().runCommand("gamemode creative @a");
		world.getServer().runCommand("kill @e[tag=seen]");
		world.getServer().runCommand("tp @a -1.5 100 1.5 0 60");
		context.waitTicks(20);
		Modules.ZOOM.enabled.set(false);
	}

	private void fourTimes(ClientGameTestContext context, String when) {
		context.waitTicks(20);
		float normal = context.computeOnClient(mc -> Game.fov());
		context.getInput().holdKey(PneumonoClient.ZOOM_KEY);
		context.waitTicks(3);
		float zoomed = context.computeOnClient(mc -> Game.fov());
		context.getInput().releaseKey(PneumonoClient.ZOOM_KEY);
		context.waitTicks(3);
		float after = context.computeOnClient(mc -> Game.fov());
		check(near(normal / zoomed, 4) && near(after, normal), "zooming 4 times, " + when + ": " + normal + " -> " + zoomed + " -> " + after);
	}

	/** The client's switches and the game's own ones are the same, whichever one the player uses. */
	private void toggles(ClientGameTestContext context) {
		for (boolean ours : new boolean[] {false, true}) {
			for (boolean on : new boolean[] {true, false}) {
				if (ours) {
					Modules.SPRINT_TOGGLE.enabled.set(on);
				} else {
					context.runOnClient(mc -> {
						mc.options.toggleSprint().set(on);
						mc.options.toggleCrouch().set(on);
					});
				}
				context.waitTicks(3);
				boolean game = context.computeOnClient(mc -> mc.options.toggleSprint().get());
				check(game == on && Modules.SPRINT_TOGGLE.enabled.get() == on, "after " + (ours ? "our" : "Minecraft's own") + " sprint toggle went " + (on ? "on" : "off") + ", ours is " + Modules.SPRINT_TOGGLE.enabled.get() + " and Minecraft's own " + game);
				if (!on) continue;
				for (var key : List.<Function<Options, KeyMapping>>of(o -> o.keySprint, o -> o.keyShift)) {
					String name = context.computeOnClient(mc -> key.apply(mc.options).getName());
					if (ours && name.equals("key.sneak")) continue;
					context.getInput().pressKey(key);
					context.waitTicks(2);
					check(context.computeOnClient(mc -> key.apply(mc.options).isDown()), "does not stay on: " + name);
					context.setScreen(() -> new MenuScreen(null));
					context.waitTicks(2);
					context.setScreen(() -> null);
					context.waitTicks(2);
					check(context.computeOnClient(mc -> key.apply(mc.options).isDown()), "is off after a menu: " + name);
					context.getInput().pressKey(key);
					context.waitTicks(2);
					check(!context.computeOnClient(mc -> key.apply(mc.options).isDown()), "does not go off again: " + name);
				}
			}
		}
	}

	/** Puts something else in a private field, and returns what was there. */
	private static Object swap(Class<?> type, String name, Object owner, Object value) {
		try {
			var field = type.getDeclaredField(name);
			field.setAccessible(true);
			Object old = field.get(owner);
			field.set(owner, value);
			return old;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** The narrator reads the client's menu and messages as it does the game's own. */
	private void narrator(ClientGameTestContext context) {
		Object real = context.computeOnClient(mc -> swap(GameNarrator.class, "narrator", mc.getNarrator(), new Narrator() {
			@Override public void say(String text, boolean interrupt, float volume) {
				said.add(text);
			}

			@Override public boolean active() {
				return true;
			}

			@Override public void clear() {}

			@Override public void destroy() {}
		}));
		context.runOnClient(mc -> mc.options.narrator().set(NarratorStatus.ALL));
		context.setScreen(() -> new MenuScreen(null));
		context.waitTick();
		context.clickScreenButton("Game");
		// Just after opening it reads the search box, like in every screen of the game with one.
		for (int i = 0; i < 2; i++) {
			narrated(context, "Theme");
			narrated(context, "Zoom");
		}
		String theme = narrated(context, "Theme");
		check(theme.contains("Theme"), "with the mouse on the Theme button of the menu, the narrator says: " + theme);
		String zoom = narrated(context, "Zoom");
		check(zoom.contains("Zoom, "), "with the mouse on the Zoom tile of the menu, the narrator says: " + zoom);
		context.runOnClient(mc -> {
			PneumonoClient.ZOOM_KEY.setKey(InputConstants.getKey("key.keyboard.x"));
			KeyMapping.resetMapping();
		});
		narrated(context, "Theme");
		String onX = narrated(context, "Zoom");
		check(onX.contains("Hold X to look closer"), "the zoom key is X, but the menu says: " + onX);
		context.runOnClient(mc -> {
			PneumonoClient.ZOOM_KEY.setKey(InputConstants.getKey("key.keyboard.c"));
			KeyMapping.resetMapping();
		});
		context.setScreen(() -> null);
		context.waitTicks(20);
		said.clear();
		context.runOnClient(mc -> Game.showMessage("Off because of its rules"));
		context.waitTicks(5);
		check(said.contains("Off because of its rules"), "the client writes something in the chat, and the narrator says: " + said);
		context.runOnClient(mc -> {
			mc.options.narrator().set(NarratorStatus.OFF);
			swap(GameNarrator.class, "narrator", mc.getNarrator(), real);
		});
	}

	/** What the narrator says while the mouse rests on this button. */
	private String narrated(ClientGameTestContext context, String label) {
		said.clear();
		double[] at = context.computeOnClient(mc -> {
			AbstractWidget w = Game.screen().children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
					.filter(child -> child.getMessage().getString().equals(label)).findFirst().orElseThrow(() -> new AssertionError("no button " + label));
			double scale = (double) mc.getWindow().getGuiScale() * Game.uiScale();
			return new double[] {(w.getX() + w.getWidth() / 2.0) * scale, (w.getY() + w.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		for (long end = System.nanoTime() + 3_000_000_000L; said.isEmpty() && System.nanoTime() < end; ) context.waitTick();
		return said.isEmpty() ? "nothing" : String.join(" / ", said);
	}

	/** A place where Tab stops, in real pixels, and the screen at that moment. */
	private record Stop(String name, boolean typing, Rectangle area, BufferedImage screen) {}

	/** Tab goes from button to button. The one it is on has to look different, or nobody can tell where they are. */
	private void keyboard(ClientGameTestContext context) {
		for (Supplier<Screen> screen : List.<Supplier<Screen>>of(() -> new MenuScreen(null), () -> MenuScreen.presets(null), () -> MenuScreen.waypoints(null), () -> new PresetScreen(null, "Clean", Presets.all().getLast().setup(), false), () -> new HudEditorScreen(null), () -> new FogEditorScreen(null))) {
			context.setScreen(screen);
			// Opening a screen puts the mouse in the middle, where it would light up what is there.
			context.getInput().setCursorPos(0, 0);
			context.waitTicks(10);
			List<Stop> stops = new ArrayList<>();
			while (stops.size() < 100) {
				context.getInput().pressKey(InputConstants.KEY_TAB);
				context.waitTick();
				Stop stop = context.computeOnClient(mc -> {
					AbstractWidget w = (AbstractWidget) Game.screen().getFocused();
					double scale = (double) mc.getWindow().getGuiScale() * Game.uiScale();
					return new Stop(w.getMessage().getString(), w instanceof EditBox,
							new Rectangle((int) (w.getX() * scale), (int) (w.getY() * scale), (int) (w.getWidth() * scale), (int) (w.getHeight() * scale)), null);
				});
				if (!stops.isEmpty() && stop.area.equals(stops.getFirst().area)) break;
				stops.add(new Stop(stop.name, stop.typing, stop.area, picture(context, "options-tab")));
			}
			String title = context.computeOnClient(mc -> Game.screen().getTitle().getString());
			check(stops.size() > 1 && stops.size() < 100, "Tab stops at " + stops.size() + " places in " + title + ", so this tests nothing");
			List<String> unseen = new ArrayList<>();
			for (Stop stop : stops) {
				// Compared with a moment when Tab was somewhere else on the screen.
				Stop other = stops.stream().filter(o -> !o.area.intersects(stop.area)).findFirst().orElseThrow();
				if (!stop.typing && !differs(stop.screen, other.screen, stop.area)) unseen.add(stop.name);
			}
			check(unseen.isEmpty(), "nothing on the screen \"" + title + "\" shows that Tab is on: " + unseen);
		}
		context.setScreen(() -> null);
	}

	private static boolean differs(BufferedImage a, BufferedImage b, Rectangle area) {
		int different = 0;
		for (int y = area.y; y < area.y + area.height; y++) {
			for (int x = area.x; x < area.x + area.width; x++) {
				int p = a.getRGB(x, y);
				int q = b.getRGB(x, y);
				if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 30) different++;
			}
		}
		return different > 10;
	}

	/** Coordinates have no letters, so the game takes their direction from the language. And joined letters are wider than single ones. */
	private void rightToLeft(ClientGameTestContext context, TestSingleplayerContext world) {
		COORDINATES.enabled.set(true);
		context.waitTicks(10);
		BitSet english = text(context, "options-english", COORDINATES);
		String language = context.computeOnClient(mc -> mc.getLanguageManager().getSelected());
		language(context, "ar_sa");
		context.waitTicks(10);
		BitSet arabic = text(context, "options-arabic", COORDINATES);
		context.setScreen(() -> new MenuScreen(null));
		context.waitTicks(5);
		context.takeScreenshot("options-arabic-menu");
		context.setScreen(() -> null);
		language(context, language);
		check(!english.isEmpty() && english.equals(arabic), "the coordinates look different in Arabic: " + english.cardinality() + " and " + arabic.cardinality() + " white pixels, at other places");
		COORDINATES.enabled.set(false);
	}

	private static void language(ClientGameTestContext context, String code) {
		CompletableFuture<Void> reload = context.computeOnClient(mc -> {
			mc.getLanguageManager().setSelected(code);
			mc.options.languageCode = code;
			return mc.reloadResourcePacks();
		});
		context.waitFor(mc -> reload.isDone(), 20 * 200);
		context.waitTicks(80);
	}

	/** The white pixels in this box, which are its text. */
	private static BitSet text(ClientGameTestContext context, String name, HudItem item) {
		context.getInput().setCursorPos(0, 0);
		return white(picture(context, name), area(context, item));
	}

	/** Where this box is in a picture. */
	private static Rectangle area(ClientGameTestContext context, HudItem item) {
		return context.computeOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale() * Game.uiScale();
			HudLayout.Box at = HudRenderer.OWN.box(item);
			return new Rectangle((int) (at.x() * scale), (int) (at.y() * scale), (int) (at.width() * scale), (int) (at.height() * scale));
		});
	}

	private static BitSet white(BufferedImage image, Rectangle area) {
		BitSet white = new BitSet();
		for (int i = 0; i < area.width * area.height; i++) {
			int color = image.getRGB(area.x + i % area.width, area.y + i / area.width);
			if ((color >> 16 & 255) > 245 && (color >> 8 & 255) > 245 && (color & 255) > 245) white.set(i);
		}
		return white;
	}

	private static BufferedImage picture(ClientGameTestContext context, String name) {
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static boolean near(double value, double wanted) {
		return Math.abs(value - wanted) < 0.03 * wanted;
	}

	private void check(boolean ok, String problem) {
		if (!ok) problems.add(problem);
	}
}
