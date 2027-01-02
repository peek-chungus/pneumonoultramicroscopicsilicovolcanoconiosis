package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.ToggleSprint;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.CrosshairShape;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.Connection;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

import javax.imageio.ImageIO;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/** The sprint toggle, crosshair, rules of servers, item counter, sidebar and chat. */
public final class NewFeaturesTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		List<Boolean> before = Modules.ALL.stream().map(m -> m.enabled.get()).toList();
		reset();
		context.getInput().resizeWindow(1920, 1080);
		// Boxes with items must also open where no world has been loaded yet.
		Modules.HUD.forEach(m -> m.enabled.set(true));
		context.setScreen(() -> new HudEditorScreen(null));
		context.waitTicks(3);
		context.takeScreenshot("features-0-editor-without-world");
		context.setScreen(() -> null);
		reset();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			crosshair(context);
			items(context, world);
			smallWindow(context);
			sidebarAndChat(context, world);
			besideTheSidebar(context, world);
		}
		reset();
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(RobotTest.onFreePort()); var connection = server.connect()) {
			Chunks.waitFor(connection);
			indicator(context);
			toggle(context, server, "sprint", o -> o.keySprint, () -> context.getInput().holdKey(o -> o.keyUp));
			hungry(context, server);
			context.getInput().releaseKey(o -> o.keyUp);
			always(context, server);
			context.runOnClient(NewFeaturesTest::staysOff);
			toggle(context, server, "sneak", o -> o.keyShift, () -> {});
			rules(context, server);
		} finally {
			reset();
			for (int i = 0; i < before.size(); i++) Modules.ALL.get(i).enabled.set(before.get(i));
			context.getInput().resizeWindow(854, 480);
		}
	}

	private static void reset() {
		for (Module m : Modules.ALL) {
			m.enabled.reset();
			m.settings().forEach(Setting::reset);
		}
	}

	private static void crosshair(ClientGameTestContext context) {
		context.takeScreenshot("features-1-crosshair-off");
		Modules.CROSSHAIR.enabled.set(true);
		for (CrosshairShape shape : CrosshairShape.values()) {
			Modules.CROSSHAIR.shape.set(shape);
			context.waitTick();
			context.takeScreenshot("features-1-crosshair-" + shape.name().toLowerCase());
		}
		Modules.CROSSHAIR.shape.reset();
		Modules.CROSSHAIR.dynamic.set(true);
		context.waitTick();
		context.takeScreenshot("features-1-crosshair-dynamic");
		Modules.CROSSHAIR.dynamic.reset();
		withoutGap(context);
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		context.takeScreenshot("features-1-menu-game");
		context.clickScreenButton("Crosshair settings");
		context.waitTick();
		context.takeScreenshot("features-1-menu-crosshair");
		Modules.CROSSHAIR.size.set(24.0);
		Modules.CROSSHAIR.thickness.set(8.0);
		Modules.CROSSHAIR.gap.set(16.0);
		context.getInput().resizeWindow(1280, 720);
		context.waitTicks(3);
		context.takeScreenshot("features-1-menu-crosshair-big");
		context.getInput().resizeWindow(1920, 1080);
		Modules.CROSSHAIR.shape.set(CrosshairShape.DOT);
		context.waitTicks(3);
		context.takeScreenshot("features-1-menu-crosshair-dot");
		Modules.CROSSHAIR.settings().forEach(Setting::reset);
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	/** Every pixel of the color must be there. The game sorts what it draws by whole GUI units, which depends on the window. */
	private static void withoutGap(ClientGameTestContext context) {
		Modules.CROSSHAIR.gap.set(0.0);
		Modules.CROSSHAIR.size.set(8.0);
		Modules.CROSSHAIR.outline.set(1.0);
		// A color that nothing else has.
		Modules.CROSSHAIR.red.set(80.0);
		Modules.CROSSHAIR.blue.set(120.0);
		for (int[] size : new int[][] {{1280, 720}, {854, 480}, {1920, 1080}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(3);
			for (int thickness : new int[] {1, 4, 6}) {
				Modules.CROSSHAIR.thickness.set((double) thickness);
				context.waitTick();
				int found = count(context.takeScreenshot("features-1-crosshair-no-gap-" + size[0] + "-" + thickness), 0x50FF78);
				int expected = CrosshairShape.CROSS.parts(8, thickness, 0, false, 1).stream().filter(p -> !p.outline()).mapToInt(p -> (p.x2() - p.x1()) * (p.y2() - p.y1())).sum();
				check(found == expected, "a crosshair without a gap, " + thickness + " thick, has " + found + " pixels of its color and not " + expected + " at " + size[0] + "x" + size[1]);
			}
		}
		Modules.CROSSHAIR.settings().forEach(Setting::reset);
	}

	private static int count(Path screenshot, int color) {
		try {
			BufferedImage image = ImageIO.read(screenshot.toFile());
			int count = 0;
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) if ((image.getRGB(x, y) & 0xFFFFFF) == color) count++;
			}
			return count;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void items(ClientGameTestContext context, TestSingleplayerContext world) {
		Modules.ITEMS.enabled.set(true);
		for (String command : List.of("give @a arrow 100", "give @a spectral_arrow 5", "give @a totem_of_undying", "give @a ender_pearl 16",
				"give @a golden_apple 3", "item replace entity @a weapon.mainhand with cooked_beef 5", "item replace entity @a weapon.offhand with shield")) world.getServer().runCommand(command);
		context.waitTicks(20);
		context.takeScreenshot("features-2-items");
		world.getServer().runCommand("give @a ender_pearl 112");
		world.getServer().runCommand("give @a arrow 993");
		context.waitTicks(20);
		context.takeScreenshot("features-2-many-items");
	}

	/** The window the launcher opens has the least room for the boxes. */
	private static void smallWindow(ClientGameTestContext context) {
		List<Boolean> before = Modules.HUD.stream().map(m -> m.enabled.get()).toList();
		Modules.HUD.forEach(m -> m.enabled.set(true));
		Modules.SPRINT_TOGGLE.enabled.set(true);
		Modules.SPRINT_TOGGLE.status.set(true);
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(2);
		context.getInput().pressKey(o -> o.keySprint);
		for (boolean items : new boolean[] {true, false}) {
			Modules.ITEMS.enabled.set(items);
			context.waitTicks(10);
			context.takeScreenshot("features-2-small-window" + (items ? "" : "-no-items"));
			check(Modules.SPRINT_STATUS.width() > 0, "the sprint status is missing");
			check(DefaultsTest.shownApart(context), "HUD boxes overlap in a small window, with the item counter " + items);
		}
		context.getInput().pressKey(o -> o.keySprint);
		context.waitTick();
		Modules.SPRINT_TOGGLE.enabled.set(false);
		for (int i = 0; i < before.size(); i++) Modules.HUD.get(i).enabled.set(before.get(i));
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(3);
	}

	private static void sidebarAndChat(ClientGameTestContext context, TestSingleplayerContext world) {
		for (String command : List.of("scoreboard objectives add kills dummy \"Skyblock\"", "scoreboard objectives setdisplay sidebar kills",
				"scoreboard players set Coins kills 10", "scoreboard players set Level kills 9", "scoreboard players set Players kills 8")) world.getServer().runCommand(command);
		context.waitTicks(10);
		Modules.HUD.getFirst().enabled.set(false);
		Modules.SIDEBAR_AND_CHAT.enabled.set(true);
		Modules.SIDEBAR_AND_CHAT.left.set(50.0);
		// Long enough for the name of the held item to fade away.
		context.waitTicks(60);
		// The new items unlock recipes, and that pop-up could slide away between the two pictures.
		context.runOnClient(Overlay::clearPopups);
		context.waitTicks(3);
		CrowdTest.compare(context, "sidebar-moved");
		Modules.CROWDS.enabled.reset();
		Modules.SIDEBAR_AND_CHAT.left.reset();
		Modules.SIDEBAR_AND_CHAT.enabled.set(false);
		check(chatLines(context, 150) == 100, "the game should keep 100 lines");
		context.takeScreenshot("features-3-sidebar-off");
		Modules.SIDEBAR_AND_CHAT.enabled.set(true);
		Modules.SIDEBAR_AND_CHAT.raise.set(30.0);
		check(chatLines(context, 150) == 250, "long chat did not keep the lines");
		context.takeScreenshot("features-3-sidebar-small-chat-raised");
		Modules.SIDEBAR_AND_CHAT.size.set(150.0);
		Modules.SIDEBAR_AND_CHAT.left.set(50.0);
		context.waitTick();
		context.takeScreenshot("features-3-sidebar-big-moved");
		for (int i = 1; i <= 12; i++) world.getServer().runCommand("scoreboard players set Line" + i + " kills " + (20 + i));
		Modules.SIDEBAR_AND_CHAT.left.set(300.0);
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(10);
		context.takeScreenshot("features-3-sidebar-15-rows");
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(3);
		Modules.SIDEBAR_AND_CHAT.hidden.set(true);
		context.waitTick();
		context.takeScreenshot("features-3-sidebar-hidden");
		Modules.SIDEBAR_AND_CHAT.enabled.set(false);
		check(chatLines(context, 1) == 100, "turned off, chat should be back to 100 lines");
	}

	/** In a low window, a big box in the corner was over the lower rows of a long sidebar. */
	private static void besideTheSidebar(ClientGameTestContext context, TestSingleplayerContext world) {
		run(world, "tp @a 0 120 0 0 0", "fill -4 118 -4 4 126 4 white_concrete hollow", "fill -3 119 -3 3 125 3 light", "gamemode spectator @a");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(40);
		sidebarIsThere(context, world, "as the game draws it");
		Modules.SIDEBAR_AND_CHAT.settings().forEach(Setting::reset);
		Modules.SIDEBAR_AND_CHAT.enabled.set(true);
		Modules.SIDEBAR_AND_CHAT.left.set(60.0);
		Modules.SIDEBAR_AND_CHAT.down.set(30.0);
		sidebarIsThere(context, world, "smaller and moved");
		Modules.SIDEBAR_AND_CHAT.enabled.set(false);

		run(world, "scoreboard objectives setdisplay sidebar", "gamemode survival @a");
		HudItem timers = Modules.HUD.stream().filter(m -> m.id.equals("clock")).findFirst().orElseThrow();
		timers.enabled.set(true);
		timers.scale.set(3.0);
		// The clock is in the corner below the sidebar, so the sidebar moves down to it.
		Modules.SIDEBAR_AND_CHAT.settings().forEach(Setting::reset);
		Modules.SIDEBAR_AND_CHAT.enabled.set(true);
		Modules.SIDEBAR_AND_CHAT.down.set(40.0);
		// Wide enough for this box beside the hotbar, and as low as before.
		context.getInput().resizeWindow(1280, 480);
		context.waitFor(mc -> !sidebarShown(), 2400);
		int[] alone = timers(context);
		run(world, "scoreboard objectives setdisplay sidebar kills");
		context.waitFor(mc -> sidebarShown(), 200);
		int[] next = timers(context), sidebar = sidebar(context);
		context.takeScreenshot("features-3-timers-and-sidebar");
		check(alone[2] > sidebar[0] && alone[1] < sidebar[3], "the sidebar at " + Arrays.toString(sidebar) + " is not in the way of the clock at " + Arrays.toString(alone) + ", so this tests nothing");
		check(next[2] <= sidebar[0] || next[1] >= sidebar[3], "the clock at " + Arrays.toString(next) + " is over the sidebar at " + Arrays.toString(sidebar));
		run(world, "scoreboard objectives setdisplay sidebar");
		context.waitTicks(5);
		check(Arrays.equals(timers(context), next), "the clock jumps while the server changes its sidebar");
		context.waitFor(mc -> !sidebarShown(), 2400);
		check(Arrays.equals(timers(context), alone), "the clock does not go back after the sidebar is gone");
		timers.enabled.reset();
		timers.scale.reset();
		Modules.SIDEBAR_AND_CHAT.down.reset();
		Modules.SIDEBAR_AND_CHAT.enabled.set(false);
		context.getInput().resizeWindow(854, 480);
	}

	/** Compares a picture with the sidebar and one without. How far it goes to the left depends on its texts. */
	private static void sidebarIsThere(ClientGameTestContext context, TestSingleplayerContext world, String how) {
		context.waitTicks(5);
		int[] expected = sidebar(context);
		BufferedImage with = Pictures.take(context, "features-3-with-sidebar");
		run(world, "scoreboard objectives setdisplay sidebar");
		context.waitTicks(5);
		BufferedImage without = Pictures.take(context, "features-3-without-sidebar");
		run(world, "scoreboard objectives setdisplay sidebar kills");
		context.waitTicks(5);
		Rectangle seen = null;
		for (int y = 0; y < with.getHeight(); y++) {
			for (int x = 0; x < with.getWidth(); x++) {
				if (Pictures.same(with.getRGB(x, y), without.getRGB(x, y))) continue;
				if (seen == null) seen = new Rectangle(x, y, 1, 1);
				else seen.add(new Rectangle(x, y, 1, 1));
			}
		}
		check(seen != null, "the sidebar, " + how + ", can't be seen");
		int unit = context.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
		int[] found = {seen.x / unit, seen.y / unit, (seen.x + seen.width) / unit, (seen.y + seen.height) / unit};
		boolean same = found[0] < expected[2] - 20 && Math.abs(found[1] - expected[1]) <= 1 && Math.abs(found[2] - expected[2]) <= 2 && Math.abs(found[3] - expected[3]) <= 1;
		check(same, "the sidebar, " + how + ", is at " + Arrays.toString(found) + ", but the boxes keep clear of " + Arrays.toString(expected));
	}

	private static int[] sidebar(ClientGameTestContext context) {
		return context.computeOnClient(mc -> Modules.SIDEBAR_AND_CHAT.covered().clone());
	}

	private static boolean sidebarShown() {
		return Modules.SIDEBAR_AND_CHAT.covered()[2] > 0;
	}

	/** Left, top, right and bottom of the clock, in units of the game's GUI. */
	private static int[] timers(ClientGameTestContext context) {
		context.waitTicks(3);
		return context.computeOnClient(mc -> {
			HudLayout.Box box = HudRenderer.OWN.box(Modules.HUD.stream().filter(m -> m.id.equals("clock")).findFirst().orElseThrow());
			float unit = Game.uiScale();
			return new int[] {Math.round(box.left() * unit), Math.round(box.top() * unit), Math.round((box.left() + box.fullWidth()) * unit), Math.round((box.top() + box.fullHeight()) * unit)};
		});
	}

	private static void run(TestSingleplayerContext world, String... commands) {
		for (String command : commands) world.getServer().runCommand(command);
	}

	/** Adds lines, and returns how many the chat holds after that. */
	private static int chatLines(ClientGameTestContext context, int add) {
		context.runOnClient(mc -> {
			for (int i = 1; i <= add; i++) Game.showMessage("line " + i);
		});
		context.waitTick();
		return context.computeOnClient(mc -> messages().size());
	}

	private static List<?> messages() {
		try {
			var field = ChatComponent.class.getDeclaredField("allMessages");
			field.setAccessible(true);
			return (List<?>) field.get(Game.chat());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** One press starts it, it lasts after the key is let go and through a menu, and the next press ends it. */
	private static void toggle(ClientGameTestContext context, TestDedicatedServerContext server, String what, Function<Options, KeyMapping> key, Runnable walk) {
		walk.run();
		context.getInput().pressKey(key);
		context.waitTicks(10);
		check(!doing(context, server, what), what + " stayed on with the feature off");
		boolean sprint = what.equals("sprint");
		Setting.Bool ours = sprint ? Modules.SPRINT_TOGGLE.enabled : Modules.SPRINT_TOGGLE.sneak;
		ours.set(true);
		context.waitTicks(2);
		check(context.computeOnClient(mc -> game(mc.options, sprint).get()), "Minecraft's own option for " + what + " did not go on with ours");
		context.getInput().pressKey(key);
		context.waitTicks(20);
		check(doing(context, server, what), what + " did not stay on after one press");
		context.takeScreenshot("features-4-" + what + "-on");
		context.setScreen(() -> new MenuScreen(null));
		context.waitTicks(5);
		context.setScreen(() -> null);
		walk.run();
		context.waitTicks(20);
		check(doing(context, server, what), what + " was lost by opening the menu");
		context.getInput().pressKey(key);
		// The game itself finishes a sprint only when the player stops walking.
		context.getInput().releaseKey(o -> o.keyUp);
		context.waitTicks(10);
		walk.run();
		context.waitTicks(20);
		check(!doing(context, server, what), what + " did not stop after the second press");
		context.runOnClient(mc -> game(mc.options, sprint).set(false));
		context.waitTicks(2);
		check(!ours.get(), "ours did not go off with Minecraft's own option for " + what);
	}

	private static OptionInstance<Boolean> game(Options options, boolean sprint) {
		return sprint ? options.toggleSprint() : options.toggleCrouch();
	}

	/** Does what holding the sprint key does, and no more. */
	private static void always(ClientGameTestContext context, TestDedicatedServerContext server) {
		Modules.SPRINT_TOGGLE.always.set(true);
		context.waitTicks(3);
		check(Modules.SPRINT_TOGGLE.on(), "always sprint does nothing, because the feature is off");
		check(!doing(context, server, "sprint"), "sprinting without walking");
		for (boolean ahead : new boolean[] {true, false}) {
			Function<Options, KeyMapping> key = ahead ? o -> o.keyUp : o -> o.keyDown;
			context.getInput().holdKey(key);
			context.waitTicks(20);
			check(doing(context, server, "sprint") == ahead, "always sprint, walking " + (ahead ? "ahead: does not sprint" : "back: sprints"));
			context.getInput().releaseKey(key);
			context.waitTicks(10);
		}
		// Dying switches the game's own toggle off.
		server.runCommand("kill @a");
		context.waitForScreen(DeathScreen.class);
		context.runOnClient(mc -> mc.player.respawn());
		context.waitFor(mc -> mc.player != null && mc.player.isAlive() && Game.screen() == null, 400);
		context.waitTicks(20);
		context.getInput().holdKey(o -> o.keyUp);
		context.waitTicks(20);
		check(doing(context, server, "sprint"), "always sprint does not sprint after dying");
		context.getInput().releaseKey(o -> o.keyUp);
		context.waitTicks(10);
		Modules.SPRINT_TOGGLE.always.set(false);
		Modules.SPRINT_TOGGLE.enabled.set(false);
		context.waitTicks(10);
	}

	/** At the next start of the game, "Always sprint" must not switch the feature on again for a player who switched it off. */
	private static void staysOff(Minecraft mc) {
		try {
			var make = ToggleSprint.class.getDeclaredConstructor();
			var tick = ToggleSprint.class.getDeclaredMethod("tick", Minecraft.class);
			make.setAccessible(true);
			tick.setAccessible(true);
			ToggleSprint started = make.newInstance();
			started.always.set(true);
			for (int i = 0; i < 3; i++) tick.invoke(started, mc);
			check(!started.enabled.get(), "always sprint switched itself on at the start of the game");
			started.always.set(false);
			tick.invoke(started, mc);
			started.always.set(true);
			tick.invoke(started, mc);
			check(started.enabled.get(), "always sprint does nothing when the player switches it on");
			started.enabled.set(false);
			tick.invoke(started, mc);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static boolean doing(ClientGameTestContext context, TestDedicatedServerContext server, String what) {
		boolean sprint = what.equals("sprint");
		boolean client = context.computeOnClient(mc -> sprint ? mc.player.isSprinting() : mc.player.isShiftKeyDown());
		boolean seen = server.computeOnServer(s -> {
			var player = s.getPlayerList().getPlayers().getFirst();
			return sprint ? player.isSprinting() : player.isShiftKeyDown();
		});
		check(client == seen, what + ": the game says " + client + " and the server " + seen);
		return client;
	}

	/** Pretends that the test server has Hypixel's address. Nothing goes off there, but the player is told once what its rules do not allow. */
	private static void rules(ClientGameTestContext context, TestDedicatedServerContext server) {
		Modules.SATURATION.enabled.set(true);
		Modules.SPRINT_TOGGLE.enabled.set(true);
		Modules.SPRINT_TOGGLE.always.set(true);
		context.waitTicks(7);
		check(told(context) == 0, "the player hears of rules on a server that the client does not know");
		String real = context.computeOnClient(mc -> mc.getCurrentServer().ip);
		context.runOnClient(mc -> mc.getCurrentServer().ip = "mc.hypixel.net:25565");
		context.waitTicks(3);
		check(told(context) == 1, "the player should hear once what the rules of Hypixel do not allow");
		context.takeScreenshot("features-5-rules");
		check(Modules.SATURATION.on(), "saturation should stay on");
		context.getInput().holdKey(o -> o.keyUp);
		context.waitTicks(20);
		check(doing(context, server, "sprint"), "always sprint should stay on");
		context.getInput().releaseKey(o -> o.keyUp);
		changeLobby(context, server);
		check(told(context) == 1, "the player heard it again after a change of lobby");
		context.runOnClient(mc -> mc.getCurrentServer().ip = real);
	}

	private static int told(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (int) messages().stream().filter(m -> m.toString().contains("The rules of Hypixel do not allow: ")).count());
	}

	/** What a network does to move a player to another of its servers. */
	private static void changeLobby(ClientGameTestContext context, TestDedicatedServerContext server) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().connection.switchToConfig());
		context.waitFor(mc -> mc.player == null);
		context.waitTicks(10);
		server.runOnServer(s -> {
			for (Connection connection : s.getConnection().getConnections()) {
				if (connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl waiting) waiting.returnToWorld();
			}
		});
		context.waitFor(mc -> mc.player != null && Game.screen() == null);
		context.waitTicks(10);
	}

	/** The text says whether the toggle is on while the player stands still, and also while the chat is open. */
	private static void indicator(ClientGameTestContext context) {
		context.waitTicks(3);
		check(!Modules.SPRINT_TOGGLE.on() && Modules.SPRINT_STATUS.lines().isEmpty(), "the sprint box shows while it is off");
		Modules.HUD.stream().filter(m -> m.id.equals("coordinates")).forEach(m -> m.enabled.set(true));
		Modules.SPRINT_TOGGLE.status.set(true);
		context.waitTicks(5);
		check(Modules.SPRINT_TOGGLE.on(), "the sprint box does nothing, because the feature is off");
		check(Modules.SPRINT_STATUS.lines().equals(List.of("Walking")), "before the key is pressed, the sprint box says " + Modules.SPRINT_STATUS.lines());
		context.takeScreenshot("features-4-indicator-off");
		context.getInput().pressKey(o -> o.keySprint);
		context.waitTicks(5);
		check(context.computeOnClient(mc -> !mc.player.isSprinting()), "the player sprints without walking");
		check(Modules.SPRINT_STATUS.lines().equals(List.of("Sprinting")), "after the key was pressed, the sprint box says " + Modules.SPRINT_STATUS.lines());
		context.takeScreenshot("features-4-indicator-on");
		check(Modules.SPRINT_TOGGLE.shownSettings().contains(Modules.SPRINT_STATUS.background), "the settings of Toggle sprint have no switch for the background of its text");
		Modules.SPRINT_STATUS.background.set(false);
		context.waitTicks(2);
		context.takeScreenshot("features-4-indicator-no-background");
		Modules.SPRINT_STATUS.background.reset();
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitTicks(5);
		check(Modules.SPRINT_STATUS.lines().equals(List.of("Sprinting")), "in the chat, the sprint box says " + Modules.SPRINT_STATUS.lines());
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		check(Modules.SPRINT_STATUS.lines().equals(List.of("Sprinting")), "after the chat, the sprint box says " + Modules.SPRINT_STATUS.lines());
		context.getInput().pressKey(o -> o.keySprint);
		context.waitTicks(5);
		check(Modules.SPRINT_STATUS.lines().equals(List.of("Walking")), "after the key was pressed again, the sprint box says " + Modules.SPRINT_STATUS.lines());
		Modules.HUD.stream().filter(m -> m.id.equals("coordinates")).forEach(m -> m.enabled.set(false));
		Modules.SPRINT_TOGGLE.enabled.set(false);
		context.waitTicks(3);
	}

	/** The toggle stays on while the player is too hungry to sprint, but the box must not claim a sprint. */
	private static void hungry(ClientGameTestContext context, TestDedicatedServerContext server) {
		Modules.SPRINT_TOGGLE.enabled.set(true);
		context.waitTicks(2);
		context.getInput().pressKey(o -> o.keySprint);
		for (int food : new int[] {20, 5}) {
			server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(food));
			context.waitTicks(10);
			check(Modules.SPRINT_STATUS.lines().equals(List.of(food == 5 ? "Too hungry" : "Sprinting")), "the sprint box says " + Modules.SPRINT_STATUS.lines() + " with food " + food);
		}
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(20));
		context.getInput().pressKey(o -> o.keySprint);
		context.waitTicks(3);
		Modules.SPRINT_TOGGLE.enabled.set(false);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
