package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Game;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** The player goes on playing while resource packs load in a world, and everything else about loading stays as the game does it. */
public final class KeepPlayingTest implements FabricClientGameTest {
	/** How often the game has started over with drawing all land. */
	public static int newLand;

	/** Loads for as long as the test wants. */
	private static final class Loading implements ReloadInstance {
		private final CompletableFuture<Void> done = new CompletableFuture<>();
		private Optional<Throwable> result;

		@Override
		public CompletableFuture<?> done() {
			return done;
		}

		@Override
		public float getActualProgress() {
			return 0.6F;
		}

		static Loading start(ClientGameTestContext context) {
			Loading loading = new Loading();
			context.runOnClient(mc -> LoadingScreens.show(mc, loading, result -> loading.result = result));
			context.waitTicks(10);
			check(context.computeOnClient(mc -> Game.loading()), "there is no loading screen");
			return loading;
		}

		void end(ClientGameTestContext context) {
			context.runOnClient(mc -> done.complete(null));
			context.waitFor(mc -> !Game.loading(), 1200);
			check(result != null && result.isEmpty(), "the game heard " + result + " from the loading screen");
		}
	}

	private record State(boolean paused, long time, Vec3 place, boolean wall) {}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		TestSingleplayerContext world = context.worldBuilder().adjustSettings(s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create();
		try {
			Chunks.waitFor(world);
			world.getServer().runCommand("execute at @a run tp @a ~ ~ ~ 0 0");
			Modules.KEEP_PLAYING.enabled.set(false);
			play(context, world, false);
			Modules.KEEP_PLAYING.enabled.set(true);
			play(context, world, true);
			fails(context);
			reload(context);
			recovers(context);
			// The world goes away while the game loads. After that there is nothing to see behind the loading screen.
			context.runOnClient(Minecraft::reloadResourcePacks);
			context.waitTick();
		} finally {
			Modules.KEEP_PLAYING.enabled.reset();
			world.close();
		}
		context.waitFor(mc -> !Game.loading() && Game.screen() instanceof TitleScreen, 1200);
		Loading loading = Loading.start(context);
		context.takeScreenshot("keep-playing-title-screen");
		loading.end(context);
	}

	/** Walks, breaks a block, opens the inventory and writes in the chat, all while the game loads. */
	private static void play(ClientGameTestContext context, TestSingleplayerContext world, boolean works) {
		String with = works ? "with" : "without";
		world.getServer().runCommand("execute at @a run fill ~-1 ~ ~3 ~1 ~2 ~3 stone");
		context.waitTicks(10);
		Loading loading = Loading.start(context);
		State before = state(context);
		context.takeScreenshot("keep-playing-" + with);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		context.getInput().holdKeyFor(options -> options.keyDown, 10);
		context.waitTicks(5);
		State after = state(context);
		check(after.paused != works, with + " it, the game is " + (after.paused ? "" : "not ") + "paused while it loads");
		check(after.time > before.time == works, with + " it, the time went from " + before.time + " to " + after.time);
		check(after.place.distanceTo(before.place) > 0.5 == works, with + " it, the player went from " + before.place + " to " + after.place);
		check(before.wall && after.wall != works, with + " it, the click " + (after.wall ? "did not break" : "broke") + " a block");
		if (works) {
			context.getInput().pressKey(options -> options.keyInventory);
			context.waitTicks(3);
			check(context.computeOnClient(mc -> Game.screen() != null), "the inventory does not open while the game loads");
			context.takeScreenshot("keep-playing-inventory");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			check(context.computeOnClient(mc -> Game.screen() == null), "the inventory does not close while the game loads");
		}
		loading.end(context);
		context.waitTicks(5);
	}

	private static State state(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			BlockPos wall = BlockPos.containing(mc.player.getEyePosition());
			boolean found = false;
			for (int i = 0; i < 6; i++) found |= mc.level.getBlockState(wall.south(i)).is(Blocks.STONE);
			return new State(mc.isPaused(), mc.level.getGameTime(), mc.player.position(), found);
		});
	}

	/** An error gets to the game as before. */
	private static void fails(ClientGameTestContext context) {
		Loading loading = Loading.start(context);
		int land = newLand;
		context.runOnClient(mc -> loading.done.completeExceptionally(new IllegalStateException("made up by a test")));
		context.waitFor(mc -> !Game.loading(), 1200);
		check(loading.result != null && loading.result.isPresent(), "nobody heard of the error");
		check(newLand == land, "the land was drawn again although nothing was loaded");
	}

	/** What the player types meanwhile stays, the land starts over only once, and a server hears nothing before the second that the game waits. */
	private static void reload(ClientGameTestContext context) {
		int land = newLand;
		long start = System.nanoTime();
		long[] end = new long[1];
		CompletableFuture<Void> done = context.computeOnClient(mc -> {
			CompletableFuture<Void> all = mc.reloadResourcePacks();
			all.thenRun(() -> end[0] = System.nanoTime());
			return all;
		});
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyChat);
		context.waitForScreen(ChatScreen.class);
		context.getInput().typeChars("still here");
		check(context.computeOnClient(mc -> Game.loading()), "the game was done loading before the test was done typing");
		context.waitFor(mc -> done.isDone() && !Game.loading(), 1200);
		String typed = context.computeOnClient(mc -> Game.screen().children().stream().filter(EditBox.class::isInstance).map(box -> ((EditBox) box).getValue()).findFirst().orElse("no chat"));
		check(typed.equals("still here"), "after loading, the chat has \"" + typed + "\"");
		check(newLand == land + 1, "the land was drawn from scratch " + (newLand - land) + " times");
		long ms = (end[0] - start) / 1_000_000;
		PneumonoClient.LOGGER.info("Keep playing test: loading took {} ms", ms);
		check(ms >= 1000, "the game said after " + ms + " ms already that it is done, and normally never before 1000");
		context.setScreen(() -> null);
		context.waitTicks(40);
		context.takeScreenshot("keep-playing-after");
	}

	/** When a pack turns out to be broken, the game loads once more without any packs, and with another kind of loading screen. */
	private static void recovers(ClientGameTestContext context) {
		String pack = "pneumono-found-broken";
		Packs.write(pack, "texts/pneumono_broken.txt", "nothing");
		Packs.use(context, pack);
		context.runOnClient(mc -> mc.triggerResourcePackRecovery(new IllegalStateException("made up by a test")));
		context.waitTick();
		context.waitFor(mc -> !Game.loading(), 1200);
		check(context.computeOnClient(mc -> mc.level != null && !mc.getResourcePackRepository().getSelectedIds().contains("file/" + pack)), "the game did not get over a broken pack");
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
