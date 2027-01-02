package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.Presets;
import dev.pneumono.client.gui.FogEditorScreen;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.PresetScreen;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.mods.OtherMod;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.HudPreset;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Snapshot;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Uses every screen of the client without a mouse. */
public final class KeyboardTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		HudPreset before = HudPreset.of(Modules.HUD);
		context.getInput().resizeWindow(640, 480);
		try {
			tiles(context);
			restingMouse(context);
			everySetting(context);
			changing(context);
			fog(context);
			presets(context);
			boxes(context);
		} finally {
			context.setScreen(() -> null);
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(mc -> {
				before.apply(Modules.HUD);
				for (Module m : Modules.ALL) {
					m.enabled.reset();
					Snapshot.reset(m);
				}
			});
		}
	}

	private static final List<Module> SLOP = List.of(Modules.WINGS, Modules.CAPES, Modules.PET, Modules.KILL_EFFECTS, Modules.MENU_BLUR, Modules.MEDIA_PLAYER, Modules.EMOTE_WHEEL);

	/** Not every tile has room in a small window. Going past the last one brings the next row. */
	private static void tiles(ClientGameTestContext context) {
		menu(context, "Mods");
		Set<String> mods = walk(context, InputConstants.KEY_TAB, 20);
		check(mods.contains(Modules.ANTI_DROP.name), "Tab does not get to the tile of Anti-drop, only to " + mods);
		menu(context, "Slop");
		Set<String> slop = walk(context, InputConstants.KEY_TAB, 24);
		for (Module m : SLOP) check(slop.contains(m.name), "Tab does not get to the tile of " + m.name + ", only to " + slop);
		for (int key : new int[] {InputConstants.KEY_TAB, InputConstants.KEY_DOWN}) {
			boolean tab = key == InputConstants.KEY_TAB;
			menu(context, "Game");
			Set<String> found = walk(context, key, 60);
			context.takeScreenshot("keyboard-tiles-" + (tab ? "tab" : "down"));
			for (Module m : Modules.TILES) {
				if (m == Modules.ANTI_DROP || SLOP.contains(m) || m instanceof OtherMod || m.category != Module.Category.VISUAL && m.category != Module.Category.GAMEPLAY) continue;
				if (tab) check(found.contains(m.name), "Tab does not get to the tile of " + m.name + ", only to " + found);
			}
			// The down key stays in its column, so it gets to any tile of the last row.
			if (!tab) check(lastRow(context).stream().anyMatch(found::contains), "the down key does not get to the last row, only to " + found);
			// And back up again.
			Set<String> back = new LinkedHashSet<>();
			for (int i = 0; i < 60; i++) {
				if (tab) context.runOnClient(mc -> Events.withShift(mc, key));
				else context.getInput().pressKey(InputConstants.KEY_UP);
				context.waitTick();
				back.add(focused(context));
			}
			check(tab ? back.containsAll(found) : List.of("Zoom", "Fullbright", "Crosshair", "Toggle sprint", "Clear view").stream().anyMatch(back::contains), tab ? "Shift and Tab get to " + back + ", and Tab alone to " + found : "the up key does not get to the first row, only to " + back);
		}
	}

	/** The tiles next to the last one, and that one. It has to be scrolled into view. */
	private static List<String> lastRow(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			List<Button> buttons = Game.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
			int y = buttons.stream().filter(b -> b.getMessage().getString().equals(Modules.LOOK.name)).findFirst().orElseThrow().getY();
			List<String> tiles = Modules.TILES.stream().map(m -> m.name).toList();
			return buttons.stream().filter(b -> b.getY() == y).map(b -> b.getMessage().getString()).filter(tiles::contains).toList();
		});
	}

	/** Presses a key this many times, and returns the names of everything that it went to. */
	private static Set<String> walk(ClientGameTestContext context, int key, int times) {
		Set<String> names = new LinkedHashSet<>();
		for (int i = 0; i < times; i++) {
			context.getInput().pressKey(key);
			context.waitTick();
			names.add(focused(context));
		}
		return names;
	}

	/** The mouse lies somewhere, often on a tile. What is chosen with the keyboard counts, until the mouse is used again. */
	private static void restingMouse(ClientGameTestContext context) {
		ZoomKey.onC(context);
		menu(context, "Game");
		double[] at = context.computeOnClient(mc -> {
			Button zoom = (Button) Game.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals("Zoom")).findFirst().orElseThrow();
			double unit = mc.getWindow().getGuiScale() * Game.uiScale();
			return new double[] {(zoom.getX() + 20) * unit, (zoom.getY() + 20) * unit};
		});
		// The game takes the first place after opening a screen as where the mouse has been all along.
		context.getInput().setCursorPos(0, 0);
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(3);
		check(says(context, "Hold C to look closer"), "the menu does not describe the tile under the mouse");
		// Next to it, because the list must not scroll.
		tabTo(context, "Crosshair");
		context.waitTicks(2);
		context.takeScreenshot("keyboard-resting-mouse");
		check(!says(context, "Hold C to look closer"), "the menu describes the tile under the resting mouse, not the one chosen with Tab");
		check(says(context, Modules.CROSSHAIR.description.substring(0, 12)), "the menu does not describe the tile chosen with Tab");
		context.getInput().setCursorPos(at[0] + 2, at[1]);
		context.waitTicks(3);
		check(!says(context, "Hold C to look closer"), "a mouse that only shakes counts as used");
		context.getInput().setCursorPos(at[0] + 40, at[1] + 10);
		context.waitTicks(3);
		check(says(context, "Hold C to look closer"), "moving the mouse does not bring back what it is on");
	}

	private static boolean says(ClientGameTestContext context, String text) {
		return context.computeOnClient(mc -> Drawn.onScreen().stream().map(Drawn.Text::text).collect(Collectors.joining(" "))).contains(text);
	}

	private static void everySetting(ClientGameTestContext context) {
		for (Module m : Modules.TILES) {
			if (m.settings().isEmpty()) continue;
			settingsOf(context, m);
			List<String> wanted = context.computeOnClient(mc -> m.shownSettings().stream().map(s -> s instanceof Setting.Text ? s.name : s.name + ": " + s.display()).toList());
			Set<String> found = walk(context, InputConstants.KEY_TAB, wanted.size() + 6);
			check(found.containsAll(wanted), "Tab does not get to every setting of " + m.name + ". It has " + wanted + ", and Tab gets to " + found);
			check(found.contains(m.name + (m.on() ? ": On" : ": Off")), "Tab does not get to the switch of " + m.name + ", only to " + found);
		}
	}

	private static void changing(ClientGameTestContext context) {
		settingsOf(context, Modules.ZOOM);
		Setting.Num factor = Modules.ZOOM.factor;
		tabTo(context, factor.name + ": " + factor.display());
		context.takeScreenshot("keyboard-setting");
		double before = factor.get();
		press(context, InputConstants.KEY_RIGHT, 3);
		check(Math.abs(factor.get() - before - 3 * factor.step) < 1e-6, "three times right moved " + before + " to " + factor.get());
		press(context, InputConstants.KEY_LEFT, 4);
		check(Math.abs(factor.get() - before + factor.step) < 1e-6, "one more time left moved " + before + " to " + factor.get());
		tabTo(context, "Zoom: On");
		press(context, InputConstants.KEY_SPACE, 1);
		check(!Modules.ZOOM.on(), "Space does not switch a feature off");
		press(context, InputConstants.KEY_RETURN, 1);
		check(Modules.ZOOM.on(), "Enter does not switch a feature on");
		// The game repeats a key that is held. Only the first press counts.
		context.getInput().holdKeyFor(InputConstants.KEY_RETURN, 30);
		check(!Modules.ZOOM.on(), "holding Enter switches back and forth");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "Escape closed the menu and not only the settings");
		check(focused(context).equals("Zoom settings"), "after leaving the settings of Zoom, Tab goes on from " + focused(context));
	}

	private static void fog(ClientGameTestContext context) {
		context.setScreen(() -> new FogEditorScreen(null));
		context.waitTicks(3);
		for (Setting<?> s : Modules.FOG.settings()) {
			String was = s.name + ": " + s.display();
			tabTo(context, was);
			press(context, InputConstants.KEY_RIGHT, 1);
			if (s.display().equals(was.substring(s.name.length() + 2))) press(context, InputConstants.KEY_LEFT, 1);
			check(!(s.name + ": " + s.display()).equals(was), "neither left nor right changes \"" + was + "\" in the fog editor");
		}
		context.takeScreenshot("keyboard-fog");
	}

	private static void presets(ClientGameTestContext context) {
		context.runOnClient(mc -> HudPreset.defaults(Modules.HUD, "clock").apply(Modules.HUD));
		context.setScreen(() -> MenuScreen.presets(null));
		context.waitTicks(3);
		for (Presets.Preset preset : Presets.all()) {
			tabTo(context, preset.name() + ", " + preset.about());
			check(onScreen(context), preset.name() + " is not on the screen when Tab gets there");
			tabTo(context, preset.name() + " details");
		}
		tabTo(context, "Save how it is now");
		check(onScreen(context), "the card that saves is not on the screen when Tab gets there");
		context.takeScreenshot("keyboard-presets");
		Presets.Preset clean = Presets.all().getLast();
		tabTo(context, clean.name() + ", " + clean.about());
		press(context, InputConstants.KEY_RETURN, 1);
		check(context.computeOnClient(mc -> Presets.inUse(clean.setup())), "Enter does not use " + clean.name());
		check(focused(context).startsWith(clean.name() + ", "), "after Enter on a preset, the keyboard is at " + focused(context));
		Set<String> buttons = walk(context, InputConstants.KEY_TAB, 20);
		check(buttons.containsAll(List.of("Copy my code", "Paste a code", "Undo", "HUD")), "Tab does not get out of the presets, only to " + buttons);
		tabTo(context, clean.name() + " details");
		press(context, InputConstants.KEY_RETURN, 1);
		context.waitForScreen(PresetScreen.class);
		buttons = walk(context, InputConstants.KEY_TAB, 10);
		check(buttons.containsAll(List.of("Preset name", "Save", "Copy code", "Undo", "Done")), "Tab does not get to everything of a preset, only to " + buttons);
	}

	private static boolean onScreen(ClientGameTestContext context) {
		return context.computeOnClient(mc -> Game.screen().getFocused().getRectangle().top() >= 0 && Game.screen().getFocused().getRectangle().bottom() <= Game.screen().height - 30);
	}

	private static void boxes(ClientGameTestContext context) {
		// As many boxes as there are, in the window that the game starts with.
		context.getInput().resizeWindow(854, 480);
		context.runOnClient(mc -> Modules.HUD.forEach(item -> item.enabled.set(true)));
		context.setScreen(() -> new HudEditorScreen(null));
		press(context, InputConstants.KEY_TAB, 2);
		context.takeScreenshot("keyboard-all-boxes");
		context.getInput().resizeWindow(640, 480);
		context.runOnClient(mc -> HudPreset.defaults(Modules.HUD, "fps", "clock").apply(Modules.HUD));
		HudItem fps = Modules.HUD.getFirst();
		context.setScreen(() -> new HudEditorScreen(null));
		context.waitTicks(3);
		tabTo(context, "FPS, 4 from the left, 4 from the top, 100 percent");
		press(context, InputConstants.KEY_RIGHT, 12);
		press(context, InputConstants.KEY_LEFT, 2);
		context.runOnClient(mc -> Events.withShift(mc, InputConstants.KEY_DOWN));
		press(context, InputConstants.KEY_PAGEUP, 2);
		context.takeScreenshot("keyboard-box");
		int[] at = context.computeOnClient(mc -> {
			HudLayout.Box box = HudRenderer.OWN.box(fps);
			return new int[] {box.left(), box.top()};
		});
		check(at[0] == 14 && at[1] == 14, "ten to the right and ten down from 4, 4 is " + at[0] + ", " + at[1]);
		check(Math.abs(fps.scale.get() - 1 - 2 * fps.scale.step) < 1e-6, "Page Up twice made the size " + fps.scale.get());
		press(context, InputConstants.KEY_DELETE, 1);
		check(fps.position.isDefault() && fps.scale.isDefault(), "Delete does not reset the box");
		Set<String> stops = walk(context, InputConstants.KEY_TAB, 8);
		check(stops.stream().anyMatch(s -> s.startsWith("Clock, ")) && stops.contains("Done"), "Tab does not get to the other box and the buttons, only to " + stops);
		check(stops.stream().noneMatch(s -> s.startsWith("CPS")), "Tab gets to a box that is off");
	}

	private static void menu(ClientGameTestContext context, String tab) {
		context.setScreen(() -> new MenuScreen(null));
		context.waitTicks(2);
		context.clickScreenButton(tab);
		context.waitTick();
	}

	/** Searches for the feature and opens its settings with Tab and Enter. */
	private static void settingsOf(ClientGameTestContext context, Module m) {
		menu(context, "HUD");
		context.getInput().typeChars(m.name);
		context.waitTick();
		tabTo(context, m.name + " settings");
		press(context, InputConstants.KEY_RETURN, 1);
		check(context.computeOnClient(mc -> Game.screen().children().stream().anyMatch(c -> c instanceof Button b && b.getMessage().getString().equals("< Back"))), "Enter does not open the settings of " + m.name);
	}

	private static void tabTo(ClientGameTestContext context, String name) {
		Set<String> found = new LinkedHashSet<>();
		for (int i = 0; i < 60; i++) {
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTick();
			String at = focused(context);
			if (at.equals(name)) return;
			found.add(at);
		}
		throw new AssertionError("Tab does not get to \"" + name + "\", only to " + found);
	}

	private static void press(ClientGameTestContext context, int key, int times) {
		for (int i = 0; i < times; i++) {
			context.getInput().pressKey(key);
			context.waitTick();
		}
	}

	/** What the narrator would read. */
	static String focused(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			GuiEventListener at = Game.screen().getFocused();
			if (at instanceof Button || at instanceof EditBox) return ((AbstractWidget) at).getMessage().getString();
			return at == null ? "nothing" : says(at);
		});
	}

	/** What the narrator reads for a row or box that is not a button of the game. */
	static String says(GuiEventListener at) {
		try {
			var says = at.getClass().getDeclaredField("says");
			says.setAccessible(true);
			return (String) ((Supplier<?>) says.get(at)).get();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
