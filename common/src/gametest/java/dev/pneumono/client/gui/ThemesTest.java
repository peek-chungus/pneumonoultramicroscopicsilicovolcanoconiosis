package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Looks;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.GlassLook;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;
import dev.pneumono.test.Chunks;
import dev.pneumono.test.WorldLoadTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.TitleScreen;

import java.util.List;
import java.util.Locale;

/** The page Themes, its saved looks, and the glass behind the menus. */
public final class ThemesTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || PneumonoClient.BASELINE) return;
		back(context);
		try {
			context.getInput().resizeWindow(1920, 1080);
			context.setScreen(TitleScreen::new);
			page(context);
			shot(context, "themes-no-world");
			context.setScreen(() -> null);
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				long before = context.computeOnClient(mc -> GlassPane.frames());
				context.waitTicks(5);
				check(context.computeOnClient(mc -> GlassPane.frames()) == before, "the glass works while no menu is open");
				glass(context);
				colors(context);
				saved(context);
				slop(context);
				small(context);
			}
		} finally {
			back(context);
			context.getInput().resizeWindow(854, 480);
			context.setScreen(TitleScreen::new);
		}
	}

	private static void back(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			for (var part : List.of(Modules.LOOK, Modules.GLASS, Modules.MENU_BLUR)) {
				part.enabled.reset();
				part.settings().forEach(Setting::reset);
			}
			for (String name : Looks.all().keySet()) Looks.delete(name);
		});
	}

	private static void page(ClientGameTestContext context) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Themes");
		click(context, "Glass", 0.5);
	}

	private static void glass(ClientGameTestContext context) {
		long before = context.computeOnClient(mc -> GlassPane.frames());
		page(context);
		for (GlassLook.Ready ready : GlassLook.Ready.values()) {
			click(context, ready.label + ",", 0.5);
			check(Modules.GLASS.look().equals(ready.look), "a click did not pick " + ready.label);
			shot(context, "themes-glass-" + ready.name().toLowerCase(Locale.ROOT));
		}
		check(context.computeOnClient(mc -> GlassPane.frames()) > before, "there was no glass behind the menu");
		context.clickScreenButton("Undo");
		check(Modules.GLASS.look().equals(GlassLook.Ready.SMOKE.look), "Undo did not bring Smoke back");
		click(context, "Shine:", 0.7);
		check(Modules.GLASS.shine.get() > 30, "the slider did not move");
		click(context, "Shine:", 0.98);
		check(Modules.GLASS.shine.isDefault(), "the arrow did not put the slider back");
		click(context, "Reset", 0.5);
		check(Modules.GLASS.look().equals(GlassLook.Ready.DEFAULT.look), "Reset did not work");
	}

	private static void colors(ClientGameTestContext context) {
		click(context, "Colors", 0.5);
		for (Theme theme : Theme.values()) {
			click(context, theme.label() + ",", 0.5);
			check(Modules.LOOK.theme.get() == theme, "a click did not pick " + theme);
			if (theme == Theme.PUMICE || theme == Theme.CUSTOM) shot(context, "themes-colors-" + theme.name().toLowerCase(Locale.ROOT));
		}
		click(context, "Basalt,", 0.5);
		click(context, "Color:", 0.85);
		check(Modules.LOOK.theme.get() == Theme.CUSTOM && Modules.LOOK.hue.get() > 180, "moving the color did not use it");
		shot(context, "themes-colors-moved");
	}

	private static void saved(ClientGameTestContext context) {
		click(context, "Save look", 0.5);
		context.getInput().typeChars("Ocean");
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTick();
		check(Looks.all().keySet().equals(java.util.Set.of("Ocean")), "saved as " + Looks.all().keySet());
		double hue = Modules.LOOK.hue.get();
		context.runOnClient(mc -> {
			Modules.LOOK.theme.reset();
			Modules.LOOK.hue.reset();
			Modules.GLASS.use(GlassLook.Ready.LIQUID.look);
		});
		click(context, "Save look", 0.5);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "Escape in the name closed the menu");
		shot(context, "themes-saved");
		click(context, "Ocean,", 0.5);
		check(Modules.LOOK.theme.get() == Theme.CUSTOM && Modules.LOOK.hue.get() == hue && Modules.GLASS.look().equals(GlassLook.Ready.DEFAULT.look), "the saved look did not come back");
		click(context, "Delete Ocean", 0.5);
		check(Looks.all().size() == 2, "one click deleted a look");
		click(context, "Delete Ocean", 0.5);
		check(Looks.all().size() == 1, "the look was not deleted");
		click(context, "Delete My look 1", 0.5);
		click(context, "Delete My look 1", 0.5);
		shot(context, "themes-nothing-saved");
		// It is there for the next time.
		check(Looks.all().isEmpty() && Looks.load(), "the looks could not be read again");
		back(context);
	}

	private static void slop(ClientGameTestContext context) {
		context.runOnClient(mc -> Modules.MENU_BLUR.amount.set(100.0));
		context.clickScreenButton("Slop");
		shot(context, "themes-slop");
		context.clickScreenButton("HUD");
		shot(context, "themes-hud-page");
		back(context);
	}

	private static void small(ClientGameTestContext context) {
		for (int[] size : new int[][] {{640, 480}, {854, 480}, {2560, 1440}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(3);
			page(context);
			shot(context, "themes-" + size[0] + "x" + size[1]);
			context.runOnClient(mc -> {
				for (var child : Game.screen().children()) {
					if (child instanceof KeyStop stop && stop.getY() > 0) check(stop.getX() >= 0 && stop.getX() + stop.getWidth() <= Game.screen().width, stop.says() + " is off the screen");
				}
			});
		}
	}

	/** With the real mouse, at this part of its width. */
	private static void click(ClientGameTestContext context, String says, double across) {
		double[] at = context.computeOnClient(mc -> {
			MenuScreen menu = (MenuScreen) Game.screen();
			KeyStop stop = menu.children().stream().filter(KeyStop.class::isInstance).map(KeyStop.class::cast).filter(s -> s.says().startsWith(says)).findFirst().orElseThrow(() -> new AssertionError("nothing says " + says));
			return new double[] {(stop.getX() + stop.getWidth() * across) * menu.dots(), (stop.getY() + stop.getHeight() * 0.5) * menu.dots()};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
	}

	private static void shot(ClientGameTestContext context, String name) {
		context.waitTicks(8);
		context.waitFor(mc -> ThemesPage.ready());
		context.waitTicks(2);
		context.takeScreenshot(name);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
