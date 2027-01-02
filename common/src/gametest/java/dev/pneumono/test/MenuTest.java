package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.Presets;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.PresetScreen;
import dev.pneumono.client.gui.TuneScreen;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Uses the Right Shift menu with the mouse and keyboard, the way a player does. */
public final class MenuTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		int width = context.computeOnClient(mc -> mc.getWindow().getScreenWidth());
		int height = context.computeOnClient(mc -> mc.getWindow().getScreenHeight());
		int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			context.getInput().resizeWindow(2560, 1440);
			scale(context, 0);
			context.getInput().pressKey(PneumonoClient.MENU_KEY);
			context.waitForScreen(MenuScreen.class);
			tabs(context);
			switching(context);
			smallTurns(context);
			keyboard(context);
			settings(context);
			searching(context);
			everything(context);
			closing(context);
			inPortal(context, world);
			benchmark(context);
			sizes(context);
			modMenu(context);
		} finally {
			context.getInput().resizeWindow(width, height);
			scale(context, scale);
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				m.settings().forEach(Setting::reset);
			}
		}
	}

	/** Every feature has a tile on exactly one tab, but the waypoints have a page of their own. */
	private static void tabs(ClientGameTestContext context) {
		int found = 0;
		for (String tab : List.of("HUD", "Game", "Boost", "Mods")) {
			context.clickScreenButton(tab);
			context.getInput().setCursorPos(0, 0);
			context.waitTick();
			context.takeScreenshot("menu-tab-" + tab.toLowerCase());
			Set<String> tiles = new HashSet<>();
			context.getInput().setCursorPos(1280, 720);
			// The button in the bar that shows all screenshots has the name of a tile.
			// More rows than this do not exist, and scrolling past the end does nothing.
			for (int row = 0; row < 5; row++) {
				for (Module m : Modules.TILES) if (m != Modules.WAYPOINTS && count(context, m.name) > (m == Modules.SCREENSHOTS ? 1 : 0)) tiles.add(m.name);
				context.getInput().scroll(-1);
				context.waitTick();
			}
			context.takeScreenshot("menu-tab-" + tab.toLowerCase() + "-end");
			found += tiles.size();
		}
		check(found == Modules.TILES.size() - 1, found + " tiles for " + (Modules.TILES.size() - 1) + " features");
	}

	/** Presses a button of a tile in the open tab. In a small window not every tile has room, so this scrolls to it. */
	static void pressTile(ClientGameTestContext context, String button) {
		double[] middle = context.computeOnClient(mc -> new double[] {mc.getWindow().getWidth() / 2.0, mc.getWindow().getHeight() / 2.0});
		context.getInput().setCursorPos(middle[0], middle[1]);
		for (int i = 0; i < 8 && !exists(context, button); i++) {
			context.getInput().scroll(-1);
			context.waitTick();
		}
		context.clickScreenButton(button);
	}

	private static long count(ClientGameTestContext context, String button) {
		return context.computeOnClient(mc -> Game.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(button)).count());
	}

	private static void switching(ClientGameTestContext context) {
		context.clickScreenButton("Game");
		boolean before = Modules.CLEAR_VIEW.on();
		click(context, "Clear view", InputConstants.MOUSE_BUTTON_LEFT);
		check(Modules.CLEAR_VIEW.on() != before, "clicking a tile did not switch it");
		context.takeScreenshot("menu-hover");
		click(context, "Clear view", InputConstants.MOUSE_BUTTON_LEFT);
		check(Modules.CLEAR_VIEW.on() == before, "clicking a tile again did not switch it back");
		context.getInput().pressKey(InputConstants.KEY_SPACE);
		context.waitTick();
		check(Modules.CLEAR_VIEW.on() == before, "Space switched the tile that was clicked last");
	}

	/** A finger that clicks can turn the wheel a little, and touchpads send many small steps. The tiles must stay where they are then. */
	private static void smallTurns(ClientGameTestContext context) {
		context.clickScreenButton("Game");
		double[] middle = context.computeOnClient(mc -> new double[] {mc.getWindow().getWidth() / 2.0, mc.getWindow().getHeight() / 2.0});
		context.getInput().setCursorPos(middle[0], middle[1]);
		List<String> top = labels(context);
		context.getInput().scroll(-1);
		context.waitTick();
		List<String> down = labels(context);
		check(!top.equals(down), "the tab Game does not scroll in this window, so this proves nothing");
		for (int click = 0; click < 2; click++) {
			for (int i = 0; i < 4; i++) context.getInput().scroll(0.1);
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			for (int i = 0; i < 4; i++) context.getInput().scroll(0.1);
			context.waitTick();
			check(down.equals(labels(context)), "a small turn of the wheel with a click moved the tiles");
		}
		// Nobody holds the mouse still while they click. Version 1.21.11 took that for typing in the search box, and the tiles went back to the top.
		for (int click = 0; click < 2; click++) {
			context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.getInput().setCursorPos(middle[0] + 3, middle[1] + click);
			context.waitTick();
			context.getInput().setCursorPos(middle[0], middle[1]);
			context.waitTick();
			context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTick();
			check(down.equals(labels(context)), "the mouse moved a little during a click, and that moved the tiles");
		}
		for (int i = 0; i < 10; i++) context.getInput().scroll(0.1);
		context.waitTick();
		check(top.equals(labels(context)), "ten small turns do not move the tiles like a whole one");
	}

	private static List<String> labels(ClientGameTestContext context) {
		return context.computeOnClient(mc -> Game.screen().children().stream().filter(Button.class::isInstance).map(c -> ((Button) c).getMessage().getString()).toList());
	}

	/** Tab goes from a tile to its dots, and typing searches from anywhere. */
	private static void keyboard(ClientGameTestContext context) {
		context.clickScreenButton("HUD");
		click(context, "Ping", InputConstants.MOUSE_BUTTON_MIDDLE);
		context.takeScreenshot("menu-hover-column-2");
		context.getInput().setCursorPos(0, 0);
		for (String expected : new String[] {"FPS", "FPS settings"}) {
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTick();
			String chosen = context.computeOnClient(mc -> Game.screen().getFocused() instanceof Button b ? b.getMessage().getString() : "nothing");
			check(chosen.equals(expected), "Tab went to " + chosen + " instead of " + expected);
			context.takeScreenshot("menu-tab-key-" + expected.toLowerCase().replace(' ', '-'));
		}
		context.getInput().typeChars("zoom");
		context.waitTick();
		check(exists(context, "Zoom") && !exists(context, "Ping"), "typing did not search after Tab");
		context.clickScreenButton("Game");
	}

	private static void settings(ClientGameTestContext context) {
		boolean before = Modules.ZOOM.on();
		click(context, "Zoom", InputConstants.MOUSE_BUTTON_RIGHT);
		check(Modules.ZOOM.on() == before, "a right click switched the tile");
		check(exists(context, "< Back"), "a right click did not open the settings");
		context.takeScreenshot("menu-settings");
		settle(context);
		Modules.ZOOM.factor.set(10.0);
		context.clickScreenButton("Reset");
		check(Modules.ZOOM.factor.get().equals(Modules.ZOOM.factor.defaultValue), "reset did nothing");
		context.runOnClient(mc -> leaveWhileSliding());
		settle(context);
		click(context, "Zoom", InputConstants.MOUSE_BUTTON_RIGHT);
		settle(context);
		context.clickScreenButton("< Back");
		settle(context);
		click(context, "Block outline settings", InputConstants.MOUSE_BUTTON_LEFT);
		check(exists(context, "< Back"), "the dots did not open the settings");
		context.takeScreenshot("menu-settings-colors");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTick();
		check(exists(context, "Block outline") && !exists(context, "< Back"), "Escape in the settings should go back to the tiles");
		settle(context);
		Modules.LOOK.theme.set(Theme.PUMICE);
		doubleClick(context, "Theme");
		context.waitTick();
		check(Modules.LOOK.theme.get() == Theme.PUMICE, "a double click on Theme changed the theme");
		Modules.LOOK.theme.reset();
		context.takeScreenshot("menu-settings-theme");
		settle(context);
		doubleClick(context, "< Back");
		context.waitTick();
		// Only this tab has it.
		check(exists(context, "Theme") && !exists(context, "< Back"), "a double click on Back changed the tab");
		settle(context);
	}

	/** Going back with Escape lets go of a slider, or the mouse would go on changing it unseen. */
	private static void leaveWhileSliding() {
		Screen menu = Game.screen();
		Button back = button("< Back");
		double x = back.getX() - 10 + Math.min(menu.width - 16, 396) - 90;
		double y = back.getY() + 23 + 8;
		menu.mouseClicked(leftButton(x, y), false);
		double held = Modules.ZOOM.factor.get();
		check(held != Modules.ZOOM.factor.defaultValue, "clicking a slider did not move it");
		menu.onClose();
		menu.mouseDragged(leftButton(x + 20, y), 20, 0);
		menu.mouseReleased(leftButton(x + 20, y));
		check(Modules.ZOOM.factor.get() == held, "the mouse still moved a slider after leaving the settings");
		Modules.ZOOM.factor.reset();
	}

	private static MouseButtonEvent leftButton(double x, double y) {
		return new MouseButtonEvent(x * Game.uiScale(), y * Game.uiScale(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
	}

	/** Both clicks in one go, because drawing 1440p without a graphics card takes too long between real ones. */
	private static void doubleClick(ClientGameTestContext context, String label) {
		context.runOnClient(mc -> {
			Button b = button(label);
			for (int i = 0; i < 2; i++) Game.screen().mouseClicked(leftButton(b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0), i == 1);
		});
	}

	/** Longer than the menu ignores clicks for after its page changed. */
	static void settle(ClientGameTestContext context) {
		try {
			Thread.sleep(450);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
		context.waitTick();
	}

	private static void searching(ClientGameTestContext context) {
		boolean before = Modules.PARTICLES.on();
		context.getInput().typeChars("particle");
		context.waitTick();
		check(!exists(context, "Fullbright"), "typing did not search");
		context.takeScreenshot("menu-search");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTick();
		check(Modules.PARTICLES.on() != before, "Enter did not switch the first result");
		context.getInput().holdKeyFor(InputConstants.KEY_RETURN, 20);
		context.waitTick();
		check(Modules.PARTICLES.on() == before, "holding Enter must switch once");
		finds(context, "idle", "Background FPS limit");
		finds(context, "night", "Fullbright");
		finds(context, "wasd", "Keystrokes");
		finds(context, "more fps", "Particle reducer");
		finds(context, "scoreboard", "Sidebar and chat");
		finds(context, "auto sprint", "Toggle sprint");
		if (Modules.SATURATION.hasTile()) {
			finds(context, "food", "Saturation");
			finds(context, "saturation", "Saturation");
		}
		if (PackMods.EFFECTS.hasTile()) finds(context, "potion effects", "Potion timer");
		finds(context, "fps counter", "FPS");
		finds(context, "items", "Item counter");
		// The same two buttons at the bottom, in the same places, whatever is typed in whichever tab.
		List<String> bottom = null;
		for (String tab : List.of("Quick access", "HUD", "Game", "Boost", "Mods", "Presets", "Waypoints")) {
			context.clickScreenButton(tab);
			for (char letter : "reset".toCharArray()) {
				context.getInput().typeChars(String.valueOf(letter));
				context.waitTick();
				List<String> now = context.computeOnClient(mc -> Game.screen().children().stream().filter(c -> c instanceof AbstractWidget w && w.isActive() && w.getY() > mc.getWindow().getGuiScaledHeight() / 2
					&& List.of("Move things around", "Copy my code", "Paste a code", "Theme", "Auto-tune", "Benchmark", "Screenshots", "All off", "Reset all", "Undo", "Done").contains(w.getMessage().getString()))
					.map(c -> ((AbstractWidget) c).getMessage().getString() + " " + ((AbstractWidget) c).getX() + " " + ((AbstractWidget) c).getY()).toList());
				check(now.size() == 2 && now.get(0).startsWith("Move things around") && now.get(1).startsWith("Screenshots"), "while searching in " + tab + " the buttons at the bottom are " + now);
				check(bottom == null || bottom.equals(now), "the buttons at the bottom moved while searching: " + bottom + " " + now);
				bottom = now;
			}
		}
		context.takeScreenshot("menu-search-nothing");
		context.clickScreenButton("HUD");
		check(exists(context, "Clock"), "a tab did not end the search");
	}

	private static void finds(ClientGameTestContext context, String query, String label) {
		context.clickScreenButton("HUD");
		context.getInput().typeChars(query);
		context.waitTick();
		check(exists(context, label), "searching " + query + " did not find " + label);
	}

	private static void everything(ClientGameTestContext context) {
		context.clickScreenButton("Game");
		Modules.ZOOM.factor.set(10.0);
		Modules.HUD.getFirst().scale.set(2.0);
		List<Boolean> before = Modules.ALL.stream().map(Module::on).toList();
		context.clickScreenButton("All off");
		check(Modules.TILES.stream().allMatch(m -> !m.enabled.get()), "All off left something on");
		context.takeScreenshot("menu-all-off");
		context.clickScreenButton("Undo");
		check(Modules.ALL.stream().map(Module::on).toList().equals(before), "Undo did not bring the switches back");
		check(!exists(context, "Undo"), "nothing is left to undo");
		context.clickScreenButton("All off");
		context.setScreen(() -> null);
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		context.clickScreenButton("Undo");
		check(Modules.ALL.stream().map(Module::on).toList().equals(before), "Undo was gone after the menu closed");
		context.clickScreenButton("Reset all");
		check(Modules.ZOOM.factor.get().equals(Modules.ZOOM.factor.defaultValue) && Modules.HUD.getFirst().scale.get() == 1, "Reset all left a setting");
		context.clickScreenButton("Undo");
		check(Modules.ZOOM.factor.get() == 10 && Modules.HUD.getFirst().scale.get() == 2, "Undo did not bring the settings back");
		Modules.ZOOM.factor.reset();
		Modules.HUD.getFirst().scale.reset();
	}

	private static void closing(ClientGameTestContext context) {
		opens(context, "HUD", "Move things around", HudEditorScreen.class);
		context.runOnClient(mc -> mc.keyboardHandler.setClipboard(Presets.all().getFirst().setup().code()));
		opens(context, "Presets", "Paste a code", PresetScreen.class);
		opens(context, "Boost", "Auto-tune", TuneScreen.class);
		context.setScreen(() -> null);
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitForScreen(MenuScreen.class);
		context.getInput().typeChars("zoom");
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() == null), "the menu key did not close the menu");
		// A letter types instead, also as the first one of a word. The press that opens the menu does not.
		bindMenu(context, InputConstants.getKey("key.keyboard.m"));
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitForScreen(MenuScreen.class);
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.getInput().typeChars("motion");
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "typing the letter of the menu key closed the menu");
		check(exists(context, "Motion blur") && !exists(context, "Clock"), "a word that starts with the menu key was not searched");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() == null), "Escape did not close the menu");
		enterAfterComingBack(context);
		// It can be a mouse button too.
		bindMenu(context, InputConstants.getKey("key.mouse.4"));
		context.getInput().holdKey(PneumonoClient.MENU_KEY);
		context.waitForScreen(MenuScreen.class);
		context.getInput().releaseKey(PneumonoClient.MENU_KEY);
		context.getInput().typeChars("zoom");
		context.waitTick();
		check(exists(context, "Zoom") && !exists(context, "Fullbright"), "typing did not search after a mouse button opened the menu");
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() == null), "a mouse button as the menu key did not close the menu");
		bindMenu(context, PneumonoClient.MENU_KEY.getDefaultKey());
	}

	/** The game shuts an inventory there, but not its own settings. */
	private static void inPortal(ClientGameTestContext context, TestSingleplayerContext world) {
		// In creative mode, the portal would take the player away at once.
		world.getServer().runCommand("gamemode survival @a");
		world.getServer().runCommand("execute at @a run setblock ~ ~ ~ nether_portal");
		context.waitTicks(5);
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitTicks(5);
		boolean open = context.computeOnClient(mc -> Game.screen() instanceof MenuScreen);
		world.getServer().runCommand("execute at @a run setblock ~ ~ ~ air");
		context.waitTicks(5);
		world.getServer().runCommand("gamemode creative @a");
		check(open, "the menu does not stay open in a nether portal");
		context.setScreen(() -> null);
	}

	/** It says how long it still takes, all the time that it runs. */
	private static void benchmark(ClientGameTestContext context) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Boost");
		context.clickScreenButton("Benchmark");
		context.waitTicks(10);
		check(context.computeOnClient(mc -> Benchmark.running()), "the benchmark did not start");
		context.takeScreenshot("menu-benchmark-running");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		check(context.computeOnClient(mc -> !Benchmark.running()), "Escape did not stop the benchmark");
		context.setScreen(() -> null);
	}

	/** The other screen gets the release of the key that opened it. */
	private static void enterAfterComingBack(ClientGameTestContext context) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("HUD");
		context.runOnClient(mc -> Game.screen().setFocused(button("Move things around")));
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitForScreen(HudEditorScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(MenuScreen.class);
		boolean before = Modules.ZOOM.on();
		context.getInput().typeChars("zoom");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTick();
		check(Modules.ZOOM.on() != before, "the first Enter after coming back from another screen did nothing");
		Modules.ZOOM.enabled.set(before);
		context.setScreen(() -> null);
	}

	private static void bindMenu(ClientGameTestContext context, InputConstants.Key key) {
		context.runOnClient(mc -> {
			PneumonoClient.MENU_KEY.setKey(key);
			KeyMapping.resetMapping();
		});
	}

	private static void opens(ClientGameTestContext context, String tab, String button, Class<? extends Screen> screen) {
		context.clickScreenButton(tab);
		context.clickScreenButton(button);
		context.waitForScreen(screen);
		context.setScreen(() -> new MenuScreen(null));
	}

	private static void sizes(ClientGameTestContext context) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		scale(context, 4);
		for (Theme theme : Theme.values()) {
			Modules.LOOK.theme.set(theme);
			context.waitTick();
			context.takeScreenshot("menu-theme-" + theme.name().toLowerCase());
		}
		Modules.LOOK.theme.reset();
		scale(context, 0);
		for (int[] size : new int[][] {{640, 480}, {854, 480}, {1920, 1080}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(3);
			context.takeScreenshot("menu-" + size[0] + "x" + size[1]);
			context.runOnClient(mc -> {
				Screen screen = Game.screen();
				for (var child : screen.children()) {
					if (!(child instanceof AbstractWidget w)) continue;
					check(w.getX() >= 0 && w.getY() >= 0 && w.getRight() <= screen.width && w.getBottom() <= screen.height,
							w.getMessage().getString() + " is off the screen at " + size[0] + "x" + size[1]);
				}
				int search = screen.children().stream().filter(EditBox.class::isInstance).mapToInt(box -> ((EditBox) box).getX()).findFirst().orElseThrow();
				check(button("Mods").getRight() < search, "the bar with the pages runs into the search box at " + size[0] + "x" + size[1]);
				check(button("Waypoints").getBottom() <= button("Move things around").getY(), "the pages in the bar run into the buttons below at " + size[0] + "x" + size[1]);
			});
		}
		context.setScreen(() -> null);
	}

	/** What Mod Menu asks every mod for, with its names. */
	public interface OtherModMenu {
		default OtherFactory getModConfigScreenFactory() { return null; }
		default Map<String, OtherFactory> getProvidedConfigScreenFactories() { return Map.of(); }
	}

	public interface OtherFactory {
		Screen create(Screen parent);
	}

	/** Mod Menu has a settings button for our client, which opens this menu and comes back to its list. */
	private static void modMenu(ClientGameTestContext context) {
		List<EntrypointContainer<OtherModMenu>> mods = FabricLoader.getInstance().getEntrypointContainers("modmenu", OtherModMenu.class);
		OtherModMenu ours = mods.stream().filter(m -> m.getProvider().getMetadata().getId().equals("pneumono")).map(EntrypointContainer::getEntrypoint).findFirst().orElse(null);
		check(ours != null && ours.getModConfigScreenFactory() != null, "Mod Menu finds no settings of our client, so its list has no button for them");
		check(ours.getProvidedConfigScreenFactories().isEmpty() && ours.equals(ours) && !ours.toString().isEmpty() && ours.hashCode() == ours.hashCode(), "what Mod Menu gets from our client is not a whole object");
		ModMetadata about = FabricLoader.getInstance().getModContainer("pneumono").orElseThrow().getMetadata();
		check(about.getIconPath(64).filter(icon -> MenuTest.class.getResource("/" + icon) != null).isPresent(), "Mod Menu has no picture of our client");
		Screen list = context.computeOnClient(mc -> new PauseScreen(false));
		context.setScreen(() -> ours.getModConfigScreenFactory().create(list));
		context.waitForScreen(MenuScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		check(context.computeOnClient(mc -> Game.screen()) == list, "our settings do not go back to Mod Menu's list");
		context.setScreen(() -> null);
	}

	private static void scale(ClientGameTestContext context, int scale) {
		context.runOnClient(mc -> mc.options.guiScale().set(scale));
		context.waitTicks(3);
	}

	private static Button button(String label) {
		return Game.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast)
				.filter(b -> b.getMessage().getString().equals(label)).findFirst().orElse(null);
	}

	private static boolean exists(ClientGameTestContext context, String label) {
		return context.computeOnClient(mc -> button(label) != null);
	}

	/** Moves the real mouse there, so that this also checks what is under it. */
	static void click(ClientGameTestContext context, String label, int mouseButton) {
		// Not every row of tiles has room.
		for (int way : new int[] {1, -1}) {
			for (int i = 0; i < 5 && !exists(context, label); i++) {
				context.getInput().scroll(way);
				context.waitTick();
			}
		}
		double[] at = context.computeOnClient(mc -> {
			Button b = button(label);
			if (b == null) throw new AssertionError("no button " + label);
			double scale = (double) mc.getWindow().getGuiScale() * Game.uiScale();
			return new double[] {(b.getX() + b.getWidth() / 2.0) * scale, (b.getY() + b.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(mouseButton);
		context.waitTick();
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
