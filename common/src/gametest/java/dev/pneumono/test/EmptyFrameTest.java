package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;

import java.util.List;

/**
 * Looks straight up, where there is almost nothing to draw. Whatever the client or a mod in the pack adds to every single frame shows best
 * there: version 10 of the pack was slower than version 5 that way, and no test had noticed. The graphics card must never get more to do than
 * it does without the client.
 */
public final class EmptyFrameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || PneumonoClient.BASELINE || !FabricLoader.getInstance().isModLoaded("vulkanmod") || FabricLoader.getInstance().isModLoaded("beryl")) return;
		CloudStatus clouds = context.computeOnClient(mc -> mc.options.cloudStatus().get());
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			world.getServer().runCommand("time set noon");
			// Tests start without clouds.
			context.runOnClient(mc -> {
				// What the mods of our packs show is there to be seen, and not work that the client could save.
				Modules.SATURATION.enabled.set(false);
				Modules.ARMOR.enabled.set(false);
				PackMods.ALL.forEach(mod -> mod.enabled.set(false));
				mc.options.cloudStatus().set(CloudStatus.FANCY);
				mc.player.setXRot(-90);
			});
			context.waitTicks(40);
			List<Sent> ours = look(context, "With the client");
			context.runOnClient(mc -> {
				for (Module m : Modules.ALL) m.enabled.set(false);
			});
			context.waitTicks(40);
			List<Sent> normal = look(context, "Without its features");
			check(ours, 1, s -> s.passes, "starts over with the screen in the middle of the frame");
			check(ours, 0, s -> s.bigLists, "has to read lists of corners that are twice as big");
			check(ours, Sent.middle(normal, s -> s.corners) / 2, s -> s.corners, "has to look at more corners");
			check(ours, Sent.middle(normal, s -> s.draws) + 16, s -> s.draws, "has to draw more things");
		} finally {
			context.runOnClient(mc -> mc.options.cloudStatus().set(clouds));
			for (Module m : Modules.ALL) m.enabled.reset();
		}
	}

	private static List<Sent> look(ClientGameTestContext context, String name) {
		context.runOnClient(mc -> Sent.start());
		context.waitTicks(40);
		context.waitFor(mc -> Sent.count() > 20, 1200);
		List<Sent> frames = context.computeOnClient(mc -> Sent.stop());
		PneumonoClient.LOGGER.info("Looking at the sky. {}: {}", name, Sent.describe(frames));
		return frames;
	}

	private static void check(List<Sent> frames, int most, java.util.function.ToIntFunction<Sent> what, String problem) {
		int found = Sent.middle(frames, what);
		if (found > most) throw new AssertionError("With nothing but the sky in view, the graphics card " + problem + ": " + found + " instead of at most " + most);
	}
}
