package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Look;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.ButtonLook;
import dev.pneumono.client.gui.ClientTitleScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.Scenery;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Supplier;

/** The title screen, the background and the buttons of the other menus, and the key for the client settings in them. */
public final class NewLookTest implements FabricClientGameTest {
	private static final int[][] SIZES = {{1920, 1080}, {2560, 1440}, {1280, 720}, {854, 480}, {640, 480}, {3440, 1440}};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		boolean on = Modules.LOOK.on();
		Modules.LOOK.enabled.set(true);
		try {
			titleScreen(context);
			themes(context);
			friends(context);
			gameMenus(context);
			menuKey(context);
			off(context);
		} finally {
			context.runOnClient(mc -> {
				Modules.LOOK.settings().forEach(Setting::reset);
				Modules.LOOK.enabled.set(on);
			});
			context.getInput().resizeWindow(854, 480);
			context.setScreen(TitleScreen::new);
		}
	}

	/** The two ways to play have a big row each, and Realms is small, in every window. */
	private static void titleScreen(ClientGameTestContext context) {
		for (Look.Font font : Look.Font.values()) {
			context.runOnClient(mc -> Modules.LOOK.font.set(font));
			for (int[] size : SIZES) {
				context.getInput().resizeWindow(size[0], size[1]);
				context.setScreen(TitleScreen::new);
				context.waitForScreen(ClientTitleScreen.class);
				ready(context);
				context.takeScreenshot("newlook-title-" + font.name().toLowerCase() + "-" + size[0] + "x" + size[1]);
				String problem = context.computeOnClient(mc -> titleProblem());
				check(problem == null, "title screen at " + size[0] + "x" + size[1] + ": " + problem);
			}
		}
		context.runOnClient(mc -> Modules.LOOK.font.reset());
		context.getInput().resizeWindow(1920, 1080);
		context.setScreen(TitleScreen::new);
		context.waitTicks(5);
		hover(context, "menu.singleplayer");
		context.takeScreenshot("newlook-title-hover");
	}

	private static String titleProblem() {
		Screen screen = Game.screen();
		AbstractWidget single = button("menu.singleplayer"), multi = button("menu.multiplayer"), realms = button("menu.online");
		List<AbstractWidget> all = screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).filter(Game::visible).toList();
		for (AbstractWidget a : all) {
			String name = a.getMessage().getString();
			if (a.getX() < 0 || a.getY() < 0 || a.getRight() > screen.width || a.getBottom() > screen.height) return name + " is off the screen";
			for (AbstractWidget b : all) {
				if (a != b && a.getX() < b.getRight() && b.getX() < a.getRight() && a.getY() < b.getBottom() && b.getY() < a.getBottom()) return name + " covers " + b.getMessage().getString();
			}
			if (a == single || a == multi) {
				for (AbstractWidget b : all) if (a != b && a.getY() < b.getBottom() && b.getY() < a.getBottom()) return name + " shares its row with " + b.getMessage().getString();
			} else if (a.getWidth() * a.getHeight() * 1.9 > single.getWidth() * single.getHeight()) {
				return name + " is nearly as big as Singleplayer";
			}
		}
		return realms.getHeight() < single.getHeight() && realms.getWidth() * 2 < single.getWidth() ? null : "Realms is too big";
	}

	/** 26.4 has a button for friends, which tells how many people want to be one. */
	private static void friends(ClientGameTestContext context) {
		boolean there = context.computeOnClient(mc -> {
			for (var child : Game.screen().children()) {
				if (!(child instanceof ButtonLook.News)) continue;
				try {
					Field count = child.getClass().getDeclaredField("incomingRequestCount");
					count.setAccessible(true);
					count.set(child, 3);
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
				return true;
			}
			return false;
		});
		check(there == PneumonoClient.MINECRAFT.contains("26"), "the button for friends is " + (there ? "" : "not ") + "there");
		context.waitTicks(3);
		if (there) context.takeScreenshot("newlook-title-friends");
	}

	/** Each theme has a picture of its own, on the title screen and blurred behind the other menus. */
	private static void themes(ClientGameTestContext context) {
		context.getInput().setCursorPos(0, 0);
		for (Theme theme : Theme.values()) {
			context.runOnClient(mc -> Modules.LOOK.theme.set(theme));
			ready(context);
			context.takeScreenshot("newlook-title-" + theme.name().toLowerCase());
			picture(context, "newlook-options-" + theme.name().toLowerCase(), () -> new OptionsScreen(new TitleScreen(), Minecraft.getInstance().options));
			context.setScreen(TitleScreen::new);
		}
		context.runOnClient(mc -> Modules.LOOK.theme.reset());
		ready(context);
	}

	private static void gameMenus(ClientGameTestContext context) {
		picture(context, "newlook-worlds", () -> new SelectWorldScreen(new TitleScreen()));
		picture(context, "newlook-servers", () -> new JoinMultiplayerScreen(new TitleScreen()));
		picture(context, "newlook-video", () -> new VideoSettingsScreen(new TitleScreen(), Minecraft.getInstance(), Minecraft.getInstance().options));
	}

	/** The key for the client settings works in the menus outside of a world too, and leads back to them. As Shift, it still types capital letters. */
	private static void menuKey(ClientGameTestContext context) {
		List<Supplier<Screen>> screens = List.of(TitleScreen::new, () -> new JoinMultiplayerScreen(new TitleScreen()), () -> new OptionsScreen(new TitleScreen(), Minecraft.getInstance().options),
				() -> new VideoSettingsScreen(new TitleScreen(), Minecraft.getInstance(), Minecraft.getInstance().options), () -> new SelectWorldScreen(new TitleScreen()));
		for (Supplier<Screen> screen : screens) {
			context.setScreen(screen);
			// The list of worlds goes on to a new one if it is empty.
			context.waitTicks(10);
			Class<?> before = context.computeOnClient(mc -> Game.screen().getClass());
			context.getInput().pressKey(PneumonoClient.MENU_KEY);
			context.waitTicks(2);
			check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "the menu key does nothing on " + before.getSimpleName());
			context.getInput().pressKey(PneumonoClient.MENU_KEY);
			context.waitTicks(2);
			check(context.computeOnClient(mc -> Game.screen().getClass()) == before, "the menu key does not lead back to " + before.getSimpleName());
			context.getInput().holdKey(PneumonoClient.MENU_KEY);
			context.waitTick();
			context.getInput().pressKey(InputConstants.KEY_A);
			context.getInput().typeChar('A');
			context.getInput().releaseKey(PneumonoClient.MENU_KEY);
			context.waitTicks(2);
			check(context.computeOnClient(mc -> Game.screen().getClass()) == before, "a capital letter opened the client settings on " + before.getSimpleName());
		}
		// Here the key would be picked for something.
		context.setScreen(() -> new KeyBindsScreen(new TitleScreen(), Minecraft.getInstance().options));
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitTicks(2);
		check(context.computeOnClient(mc -> Game.screen() instanceof KeyBindsScreen), "the menu key left the key binds");
	}

	/** Without it, all of the game's own menus are as they came. */
	private static void off(ClientGameTestContext context) {
		context.setScreen(() -> new OptionsScreen(new TitleScreen(), Minecraft.getInstance().options));
		check(paints(context), "the options were not drawn in the client's style");
		check(windowTitle(context).startsWith("Magma Client - Minecraft"), "the window is called " + windowTitle(context));
		context.runOnClient(mc -> Modules.LOOK.enabled.set(false));
		context.waitTicks(20);
		context.takeScreenshot("newlook-off");
		check(!paints(context), "something of the client's is drawn in the options although the look is off");
		check(windowTitle(context).startsWith("Minecraft"), "the look is off, and the window is called " + windowTitle(context));
		context.runOnClient(mc -> Modules.LOOK.enabled.set(true));
	}

	private static String windowTitle(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			try {
				Method title = Minecraft.class.getDeclaredMethod("createTitle");
				title.setAccessible(true);
				return (String) title.invoke(mc);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private static boolean paints(ClientGameTestContext context) {
		context.waitTicks(5);
		int before = context.computeOnClient(mc -> Drawn.painted);
		context.waitTicks(5);
		return context.computeOnClient(mc -> Drawn.painted) > before;
	}

	private static void picture(ClientGameTestContext context, String name, Supplier<Screen> screen) {
		context.setScreen(screen);
		context.waitTicks(20);
		context.takeScreenshot(name);
	}

	private static void ready(ClientGameTestContext context) {
		context.waitFor(mc -> Scenery.SHARED.ready());
		context.waitTicks(5);
		context.waitFor(mc -> !(Game.screen() instanceof ClientTitleScreen title) || title.logoReady());
		context.waitTicks(2);
	}

	private static AbstractWidget button(String key) {
		return Game.screen().children().stream().filter(c -> c instanceof AbstractWidget w && w.getMessage().equals(Component.translatable(key))).map(AbstractWidget.class::cast).findFirst().orElseThrow();
	}

	private static void hover(ClientGameTestContext context, String key) {
		double[] at = context.computeOnClient(mc -> {
			AbstractWidget b = button(key);
			int scale = mc.getWindow().getGuiScale();
			return new double[] {(b.getX() + b.getWidth() / 2.0) * scale, (b.getY() + b.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(10);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
