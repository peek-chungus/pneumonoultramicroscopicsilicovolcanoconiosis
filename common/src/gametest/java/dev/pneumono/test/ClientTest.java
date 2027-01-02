package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WorldLoadTimer;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.Screen;

import java.util.Properties;

/** Drives the real game: a singleplayer world, then a separate multiplayer server. */
public final class ClientTest implements FabricClientGameTest {
	/** The view distance that the game got the land of the last new world ready for. */
	public static volatile int distance;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		ZoomKey.onC(context);
		for (Module m : Modules.ALL) m.enabled.set(true);
		Modules.PARTICLES.enabled.set(false);

		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false)
				.adjustSettings(s -> {
					s.setSeed("8675309");
					cancelledWorld();
				}).create()) {
			Chunks.waitFor(world);
			check(backgroundFps(context) == 5, "the background FPS limit does not work");
			check(WorldLoadTimer.lastSeconds() > 0, "the world load was not timed");
			world.getServer().runCommand("give @a diamond_chestplate");
			world.getServer().runCommand("effect give @a speed 120 1");
			context.waitTicks(20);
			context.takeScreenshot("1-hud");

			float normal = fov(context);
			context.getInput().holdKey(PneumonoClient.ZOOM_KEY);
			context.waitTicks(20);
			float zoomed = fov(context);
			check(Math.abs(normal / 4 - zoomed) < 0.5, "zoom: " + normal + " -> " + zoomed);
			context.takeScreenshot("2-zoom");
			context.getInput().releaseKey(PneumonoClient.ZOOM_KEY);
			context.waitTicks(20);
			check(Math.abs(fov(context) - normal) < 0.5, "zoom did not go back");

			context.getInput().pressKey(PneumonoClient.MENU_KEY);
			context.waitForScreen(MenuScreen.class);
			context.takeScreenshot("3-menu");
			context.setScreen(() -> new HudEditorScreen(null));
			context.takeScreenshot("4-hud-editor");
			context.setScreen(() -> null);
		}
		check(context.computeOnClient(mc -> Game.cameraEntity() == null), "the camera holds on to the old world");

		Properties settings = RobotTest.onFreePort();
		settings.setProperty("view-distance", "3");
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(settings)) {
			// The normal game gets the land ready for the player's own view distance first, and then once more
			Modules.FEWER_FREEZES.enabled.set(false);
			join(context, server, 7);
			Modules.FEWER_FREEZES.enabled.set(true);
			join(context, server, 3);
		}
	}

	private static void join(ClientGameTestContext context, TestDedicatedServerContext server, int expected) {
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(7);
			mc.options.setServerRenderDistance(0); // As if this was the first world since the game started
		});
		try (var connection = server.connect()) {
			check(distance == expected, "the game got the land ready for a view distance of " + distance + " and not " + expected);
			check(context.computeOnClient(mc -> mc.options.getEffectiveRenderDistance()) == 3, "the game does not use the view distance of the server");
			context.runOnClient(mc -> mc.options.renderDistance().set(3)); // The next line waits for all land that the player wants to see
			Chunks.waitFor(connection);
			check(backgroundFps(context) == 30, "background FPS below 30 on a server");
			check(server.computeOnServer(s -> s.getPlayerList().getPlayers().size()) == 1, "not connected to the server");
			context.waitTicks(20);
			context.takeScreenshot("5-multiplayer");
		}
	}

	/** Saying no to a warning after pressing Create brings the Create World screen back. */
	private static void cancelledWorld() {
		Screen create = Game.screen();
		WorldLoadTimer.clickedCreate();
		Game.setScreen(new MenuScreen(null));
		Game.setScreen(create);
		check(!WorldLoadTimer.running(), "the world load is still timed after going back");
	}

	/** The game's FPS limit without window focus, with our setting at its lowest. */
	private static int backgroundFps(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			boolean active = mc.isWindowActive();
			Focus.set(mc, false);
			Modules.BACKGROUND_FPS.limit.set(5.0);
			int fps = mc.getFramerateLimitTracker().getFramerateLimit();
			Modules.BACKGROUND_FPS.limit.reset();
			Focus.set(mc, active);
			return fps;
		});
	}

	private static float fov(ClientGameTestContext context) {
		return context.computeOnClient(mc -> Game.fov());
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
