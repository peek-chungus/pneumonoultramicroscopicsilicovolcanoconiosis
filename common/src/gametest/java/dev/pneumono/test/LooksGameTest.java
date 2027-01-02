package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.ClientTitleScreen;
import dev.pneumono.client.gui.FogEditorScreen;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.HudPresetScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudPreset;
import dev.pneumono.core.Theme;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.InputType;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

/** Title screen, themes and HUD presets. */
public final class LooksGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		boolean on = Modules.LOOK.on();
		Modules.LOOK.enabled.set(true);
		context.setScreen(TitleScreen::new);
		context.waitForScreen(ClientTitleScreen.class);
		context.waitTicks(2);
		context.getInput().setCursorPos(0, 0);
		for (Theme theme : Theme.values()) {
			Modules.LOOK.theme.set(theme);
			context.waitTicks(2);
			context.takeScreenshot("looks-title-" + theme.name().toLowerCase());
			context.setScreen(() -> new MenuScreen(null));
			context.takeScreenshot("looks-menu-" + theme.name().toLowerCase());
			context.setScreen(() -> null);
			context.waitForScreen(ClientTitleScreen.class);
		}
		Modules.LOOK.theme.reset();
		sizes(context);
		narrow(context);
		fogEditor(context);

		int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
		context.runOnClient(mc -> mc.options.guiScale().set(1));
		context.getInput().resizeWindow(2560, 1440);
		context.waitTicks(3);
		context.takeScreenshot("looks-title-scale-1");
		context.runOnClient(mc -> mc.options.guiScale().set(scale));
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(3);

		tabGoesDown(context);
		quitUnderTheMouse(context);
		realmsNews(context);

		press(context, "menu.singleplayer");
		context.waitTicks(5);
		check(context, "singleplayer opened " + name(context), context.computeOnClient(mc -> !(Game.screen() instanceof TitleScreen)));
		context.setScreen(() -> null);
		press(context, "menu.options");
		context.waitForScreen(OptionsScreen.class);
		context.setScreen(() -> null);
		press(context, "Client settings");
		context.waitForScreen(MenuScreen.class);

		Modules.LOOK.enabled.set(false);
		context.setScreen(() -> null);
		check(context, "off should show the normal title screen", context.computeOnClient(mc -> Game.screen().getClass() == TitleScreen.class));
		context.waitTicks(20);
		context.takeScreenshot("looks-title-normal");
		press(context, "Client settings");
		context.waitForScreen(MenuScreen.class);
		context.setScreen(() -> null);
		Modules.LOOK.enabled.set(true);
		context.setScreen(() -> null);

		HudPreset before = HudPreset.of(Modules.HUD);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			context.setScreen(() -> new HudPresetScreen(null));
			context.takeScreenshot("looks-presets-now");
			String shared = HudPreset.defaults(Modules.HUD, "clock").code();
			context.runOnClient(mc -> mc.keyboardHandler.setClipboard(shared));
			press(context, "Paste code");
			check(context, "pasting must not change the HUD", HudPreset.of(Modules.HUD).equals(before));
			context.takeScreenshot("looks-presets-pasted");
			press(context, "Use this");
			check(context, "the pasted HUD was not used", HudPreset.of(Modules.HUD).code().equals(shared));
			press(context, "Undo");
			check(context, "undo did not bring the HUD back", HudPreset.of(Modules.HUD).equals(before));
			for (int i = 1; i <= 4; i++) {
				int row = i;
				context.runOnClient(mc -> Game.screen().mouseClicked(new MouseButtonEvent((Math.max(8, Game.screen().width / 2 - 200) + 20) * Game.uiScale(), (32 + 15 * row + 5) * Game.uiScale(),
						new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false));
				context.takeScreenshot("looks-presets-" + i);
			}
			context.setScreen(() -> new MenuScreen(null));
			context.takeScreenshot("looks-menu-world");
			context.setScreen(() -> new HudEditorScreen(null));
			context.takeScreenshot("looks-editor-world");
			context.setScreen(() -> null);
			world.getServer().runCommand("time set midnight");
			context.waitTicks(20);
			pauseMenu(context);
		}
		context.waitForScreen(ClientTitleScreen.class);
		Modules.LOOK.enabled.set(on);
	}

	/** After "Save and Quit to Title", the mouse is on "Quit Game". The second click of a double click must not end the game. */
	private static void quitUnderTheMouse(ClientGameTestContext context) {
		boolean running = context.computeOnClient(mc -> {
			Game.setScreen(new TitleScreen());
			// After a key, buttons do not listen to the mouse until it is used again.
			mc.setLastInputType(InputType.MOUSE);
			Button quit = buttons(Game.screen()).stream().filter(b -> b.getMessage().equals(Component.translatable("menu.quit"))).findFirst().orElseThrow();
			Game.screen().mouseClicked(new MouseButtonEvent(quit.getX() + 5, quit.getY() + 5, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
			return mc.isRunning();
		});
		check(context, "a double click on \"Save and Quit to Title\" would end the game", running);
	}

	/** An invite to a Realm and news about them are shown at our button for Realms, as the game's own title screen does it. */
	private static void realmsNews(ClientGameTestContext context) {
		Modules.LOOK.moving.set(false);
		// The character can wear a moving cape.
		boolean character = Modules.SKINS.on();
		context.runOnClient(mc -> Modules.SKINS.enabled.set(false));
		context.setScreen(TitleScreen::new);
		context.waitTicks(3);
		BufferedImage without = Pictures.take(context, "looks-title-no-realms-news");
		realmsNews(context, true);
		context.waitTicks(3);
		BufferedImage with = Pictures.take(context, "looks-title-realms-news");
		realmsNews(context, false);
		Modules.LOOK.moving.reset();
		context.runOnClient(mc -> Modules.SKINS.enabled.set(character));
		context.setScreen(TitleScreen::new);

		Rectangle changed = new Rectangle(-1, -1);
		for (int y = 0; y < with.getHeight(); y++) {
			for (int x = 0; x < with.getWidth(); x++) if (with.getRGB(x, y) != without.getRGB(x, y)) changed.add(new Rectangle(x, y, 1, 1));
		}
		// Two pictures with 14 units in both directions and a gap of 2.
		Rectangle expected = context.computeOnClient(mc -> {
			Button realms = buttons(Game.screen()).stream().filter(b -> b.getMessage().equals(Component.translatable("menu.online"))).findFirst().orElseThrow();
			int unit = mc.getWindow().getGuiScale();
			return new Rectangle((realms.getRight() - 28) * unit, (realms.getY() - 10) * unit, 30 * unit, 14 * unit);
		});
		check(context, "an invite to a Realm and news about them should be shown at " + expected + ", but this changed: " + changed, changed.equals(expected));
	}

	/** Stands in for the answer of the servers that have the Realms. */
	private static void realmsNews(ClientGameTestContext context, boolean some) {
		context.runOnClient(mc -> {
			try {
				Field field = TitleScreen.class.getDeclaredField("realmsNotificationsScreen");
				field.setAccessible(true);
				Object news = field.get(Game.screen());
				set(news, "validClient", CompletableFuture.completedFuture(some));
				set(news, "numberOfPendingInvites", some ? 1 : 0);
				set(news, "hasUnreadNews", some);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private static void set(Object owner, String name, Object value) throws ReflectiveOperationException {
		Field field = owner.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(owner, value);
	}

	/** The pause menu leads to the settings and back, and keeps its buttons apart and on the screen. */
	private static void pauseMenu(ClientGameTestContext context) {
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(PauseScreen.class);
		for (int[] size : new int[][] {{2560, 1440}, {640, 480}, {854, 480}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(3);
			context.takeScreenshot("looks-pause-" + size[0] + "x" + size[1]);
			for (int visit = 0; visit < 2; visit++) {
				String problem = context.computeOnClient(mc -> pauseProblem(Game.screen()));
				check(context, "pause menu at " + size[0] + "x" + size[1] + ": " + problem, problem == null);
				press(context, "Client settings");
				context.waitForScreen(MenuScreen.class);
				context.waitTicks(2);
				check(context, "the world runs on behind settings that were opened from the pause menu", context.computeOnClient(mc -> mc.isPaused()));
				context.getInput().pressKey(InputConstants.KEY_ESCAPE);
				context.waitForScreen(PauseScreen.class);
			}
			tabGoesDown(context);
		}
		brighterWhilePaused(context);
		pauseIcons(context);
		context.setScreen(() -> new MenuScreen(null));
		context.waitTicks(2);
		check(context, "settings that were opened in the middle of the game paused it", !context.computeOnClient(mc -> mc.isPaused()));
		context.setScreen(() -> new PauseScreen(false));
		check(context, "F3 and Esc should pause without any button", context.computeOnClient(mc -> buttons(Game.screen()).isEmpty()));
		context.setScreen(() -> null);
	}

	/** 26.4.1 has a row of four icons there. With us these are two buttons like the others, which lead to the same, and nothing else moves. */
	private static void pauseIcons(ClientGameTestContext context) {
		if (!Language.getInstance().has("gui.friends.open")) return;
		Modules.LOOK.gameButtons.set(false);
		context.setScreen(() -> new PauseScreen(true));
		context.waitTicks(3);
		context.takeScreenshot("looks-pause-icons");
		Map<String, String> before = context.computeOnClient(mc -> places(Game.screen()));
		Modules.LOOK.gameButtons.reset();
		context.setScreen(() -> new PauseScreen(true));
		context.waitTicks(3);
		context.takeScreenshot("looks-pause-no-icons");
		Map<String, String> after = context.computeOnClient(mc -> places(Game.screen()));
		List<String> icons = List.of("Other Players", "Report Bugs", "Give Feedback");
		check(context, "without our look, the pause menu has only " + before.keySet(), before.keySet().containsAll(icons) && before.containsKey("Friends") && !before.containsKey("Useless..."));
		int[] row = {Integer.parseInt(before.get("Friends").split(" ")[1]), Integer.parseInt(before.get("Statistics").split(" ")[0])};
		before.keySet().removeAll(icons);
		before.put("Friends", before.get("Advancements").split(" ")[0] + " " + row[0] + " 98");
		before.put("Useless...", row[1] + " " + row[0] + " 98");
		check(context, "the pause menu should have " + before + " but has " + after, before.equals(after));
		press(context, "Useless...");
		context.waitTicks(3);
		context.takeScreenshot("looks-pause-more");
		String more = context.computeOnClient(mc -> buttons(Game.screen()).stream().map(b -> b.getMessage().getString()).toList().toString());
		check(context, "the page behind it has " + more, more.equals("[Other Players, Report Bugs, Give Feedback, Back]"));
		check(context, "the world runs on behind the page", context.computeOnClient(mc -> mc.isPaused()));
		press(context, "Back");
		context.waitForScreen(PauseScreen.class);
		for (String name : icons) {
			press(context, "Useless...");
			// Nobody else can join this world, so the first one can't be pressed otherwise.
			context.runOnClient(mc -> buttons(Game.screen()).forEach(b -> b.active = true));
			press(context, name);
			context.waitForScreen(name.equals(icons.getFirst()) ? SocialInteractionsScreen.class : ConfirmLinkScreen.class);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitForScreen(PauseScreen.class);
		}
		press(context, "Friends");
		context.waitTicks(3);
		context.takeScreenshot("looks-pause-friends");
		check(context, "the button for friends opens nothing", context.computeOnClient(mc -> Game.screen() != null && !(Game.screen() instanceof PauseScreen)));
	}

	/** Where each button is, and how wide. */
	private static Map<String, String> places(Screen screen) {
		Map<String, String> places = new TreeMap<>();
		for (Button b : buttons(screen)) places.put(b.getMessage().getString(), b.getX() + " " + b.getY() + " " + b.getWidth());
		return places;
	}

	/** The Tab key goes from row to row until it has been to every wide button. Icons may come in between. */
	private static void tabGoesDown(ClientGameTestContext context) {
		List<Button> all = context.computeOnClient(mc -> buttons(Game.screen()).stream().filter(b -> b.active && !(b instanceof PlainTextButton)).toList());
		int left = (int) all.stream().filter(LooksGameTest::wide).count();
		int before = 0;
		context.runOnClient(mc -> Game.screen().clearFocus());
		for (int i = 0; i < all.size() && left > 0; i++) {
			context.getInput().pressKey(InputConstants.KEY_TAB);
			Button now = context.computeOnClient(mc -> Game.screen().getFocused() instanceof Button b ? b : null);
			if (now == null || !wide(now)) continue;
			check(context, "the Tab key went up from " + before + " to " + now.getY() + ", " + now.getMessage().getString(), now.getY() >= before);
			before = now.getY();
			left--;
		}
		check(context, "the Tab key did not get to " + left + " buttons", left == 0);
	}

	private static boolean wide(Button button) {
		return button.getWidth() > 24;
	}

	/** The game works out no new light while it is paused, but the player wants to see what Fullbright does. */
	private static void brighterWhilePaused(ClientGameTestContext context) {
		// Beryl's shaders, which are on in a new folder, work out the light of the ground without the game's light texture.
		boolean shaders = Modules.SHADERS.enabled.get();
		Modules.SHADERS.enabled.set(false);
		Modules.FULLBRIGHT.enabled.set(false);
		context.getInput().resizeWindow(1920, 1080);
		press(context, "Client settings");
		context.waitForScreen(MenuScreen.class);
		// Beryl's screenshots are a few frames old.
		context.waitTicks(10);
		double dark = brightness(context, "looks-paused-dark");
		Modules.FULLBRIGHT.enabled.set(true);
		context.waitTicks(10);
		double light = brightness(context, "looks-paused-fullbright");
		Modules.FULLBRIGHT.enabled.reset();
		Modules.SHADERS.enabled.set(shaders);
		context.getInput().resizeWindow(854, 480);
		check(context, "Fullbright went from " + dark + " to " + light + " while the game was paused", light > dark + 10);
	}

	/** In the strip on the left that the menu leaves free. */
	private static double brightness(ClientGameTestContext context, String name) {
		return Pictures.brightness(context.takeScreenshot(name), 0.01, 0.35, 0.1, 0.65);
	}

	private static String pauseProblem(Screen screen) {
		List<Button> buttons = buttons(screen);
		if (buttons.stream().filter(b -> b.getMessage().getString().equals("Client settings")).count() != 1) return "not one settings button";
		for (Button a : buttons) {
			if (a.getX() < 0 || a.getY() < 0 || a.getRight() > screen.width || a.getBottom() > screen.height) return a.getMessage().getString() + " is off the screen";
			for (Button b : buttons) {
				if (a != b && a.getX() < b.getRight() && b.getX() < a.getRight() && a.getY() < b.getBottom() && b.getY() < a.getBottom()) {
					return a.getMessage().getString() + " covers " + b.getMessage().getString();
				}
			}
		}
		return null;
	}

	private static List<Button> buttons(Screen screen) {
		return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
	}

	private static void sizes(ClientGameTestContext context) {
		int[][] sizes = {{640, 480}, {1280, 720}, {1920, 1080}, {854, 480}, {2560, 1440}};
		for (int[] size : sizes) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(3);
			context.takeScreenshot("looks-title-" + size[0] + "x" + size[1]);
			context.setScreen(() -> new HudPresetScreen(null));
			context.takeScreenshot("looks-presets-" + size[0] + "x" + size[1]);
			context.setScreen(() -> null);
		}
	}

	/** With the Unicode font, everything is drawn at twice the size or more, also in a small window. */
	private static void narrow(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.options.forceUnicodeFont().set(true));
		context.getInput().resizeWindow(400, 900);
		context.waitTicks(10);
		context.takeScreenshot("looks-title-narrow");
		String covered = context.computeOnClient(mc -> {
			for (var child : Game.screen().children()) {
				if (!(child instanceof PlainTextButton line)) continue;
				for (Drawn.Text text : Drawn.onScreen()) {
					if (!text.text().equals(line.getMessage().getString()) && text.overlaps(line.getX(), line.getY(), line.getX() + line.getWidth(), line.getY() + line.getHeight())) return text.text();
				}
			}
			return null;
		});
		int width = context.computeOnClient(mc -> Game.screen().width);
		boolean inside = context.computeOnClient(mc -> Game.screen().children().stream().allMatch(c -> !(c instanceof Button b) || b.getX() >= 0 && b.getX() + b.getWidth() <= Game.screen().width));
		context.runOnClient(mc -> mc.options.forceUnicodeFont().set(false));
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(10);
		check(context, "the window was not narrow, but " + width, width == 200);
		check(context, "\"" + covered + "\" is drawn over the copyright line", covered == null);
		check(context, "a button runs off the side of a narrow window", inside);
	}

	/** All of it has to be on the screen, also in windows with less room than the game promises. */
	private static void fogEditor(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			mc.options.forceUnicodeFont().set(true);
			Modules.FOG.enabled.set(true); // For the line at the bottom
		});
		String problem = null;
		for (int[] size : new int[][] {{320, 240}, {400, 900}, {1784, 339}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.setScreen(() -> new FogEditorScreen(null));
			context.waitTicks(3);
			context.takeScreenshot("looks-fog-editor-" + size[0] + "x" + size[1]);
			if (problem == null) problem = context.computeOnClient(mc -> RobotTest.layoutProblem());
			context.setScreen(() -> null);
		}
		context.runOnClient(mc -> {
			Modules.FOG.enabled.reset();
			mc.options.forceUnicodeFont().set(false);
		});
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(10);
		check(context, problem, problem == null);
	}

	/** Presses a button by its translation key or its text, through the button itself. */
	private static void press(ClientGameTestContext context, String label) {
		context.clickScreenButton(label);
	}

	private static String name(ClientGameTestContext context) {
		return context.computeOnClient(mc -> String.valueOf(Game.screen()));
	}

	private static void check(ClientGameTestContext context, String problem, boolean ok) {
		if (!ok) throw new AssertionError(problem);
	}
}
