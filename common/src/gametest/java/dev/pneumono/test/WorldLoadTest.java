package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WorldLoadTimer;
import dev.pneumono.client.platform.Game;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * Compares new-world loading with our features off and on. The same seeds are used for both and the order alternates,
 * because the game gets faster the longer it runs. The spawn point must match, or the features changed the world.
 */
public final class WorldLoadTest implements FabricClientGameTest {
	private static final String SEEDS = System.getProperty("pneumono.worldLoadSeeds");
	/** Compares the game with itself, to see how much it varies without us. */
	private static final boolean CONTROL = Boolean.getBoolean("pneumono.worldLoadControl");

	/** "on" or "off": times only the first world after launch, after five seconds on the Create World screen. */
	private static final String FIRST = System.getProperty("pneumono.firstWorld");

	/** "new" or "again": runs only the tests of the start. */
	public static final String START = System.getProperty("pneumono.startTest");

	/** Whether only one of the special tests should run, so that the normal ones stay out of the way. */
	public static boolean requested() {
		return special() || START != null;
	}

	/** The same for the tests of the start. */
	public static boolean special() {
		return SEEDS != null || PneumonoClient.BASELINE || RobotTest.requested();
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (SEEDS == null) return;
		if (FIRST != null) {
			boolean on = FIRST.equals("on");
			System.out.printf("FIRSTLOAD %s %.2f%n", FIRST, load(context, SEEDS, on).seconds);
			return;
		}
		load(context, "warmup", false);
		int n = 0;
		for (String seed : SEEDS.split(",")) {
			boolean first = n++ % 2 == 0;
			Result a = load(context, seed, first);
			Result b = load(context, seed, !first);
			Result on = first ? a : b;
			Result off = first ? b : a;
			System.out.printf("LOADTEST seed=%s off=%.2f on=%.2f spawnOff=%s spawnOn=%s%n", seed, off.seconds, on.seconds, off.spawn, on.spawn);
		}
	}

	private record Result(double seconds, String spawn) {}

	private static Result load(ClientGameTestContext context, String seed, boolean on) {
		Modules.FAST_WORLD_LOAD.enabled.set(on && !CONTROL);
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed(seed);
			if (FIRST != null) pause();
		}).create()) {
			context.waitFor(mc -> mc.player != null && Game.screen() == null);
			String spawn = world.getServer().computeOnServer(s -> s.getWorldData().overworldData().getRespawnData().pos().toShortString());
			return new Result(WorldLoadTimer.lastSeconds(), spawn);
		}
	}

	private static void pause() {
		try {
			Thread.sleep(5000);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
