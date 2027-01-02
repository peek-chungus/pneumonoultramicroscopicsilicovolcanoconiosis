package dev.pneumono.test;

import dev.pneumono.client.DarkEdge;
import dev.pneumono.client.LighterShaders;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.TextureFilteringMethod;

import java.awt.image.BufferedImage;

/** Checks that where "Faster drawing" gives the graphics card less to do, every pixel stays the same. */
public final class GraphicsCardTest implements FabricClientGameTest {
	/** Blocks without holes, with holes and see-through ones, in stripes from right below the eyes to far away. */
	private static final String[] FLOOR = {"bookshelf", "oak_leaves[persistent=true]", "tnt", "red_stained_glass", "crafting_table", "iron_bars", "gold_ore", "ice"};
	/** Draws pictures on the screen, also the dark edge. */
	private static final String SCREEN_SHADER = "shaders/core/position_tex_color.fsh";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || PneumonoClient.BASELINE) return;
		TextureFilteringMethod filter = context.computeOnClient(mc -> mc.options.textureFiltering().get());
		boolean edge = context.computeOnClient(mc -> mc.options.vignette().get());
		for (Module m : Modules.ALL) m.enabled.set(false);
		Packs.write("pneumono-screen", SCREEN_SHADER, Packs.read(context, SCREEN_SHADER) + "\n// Not the game's own any more\n");
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			world.getServer().runCommand("gamemode spectator @a");
			for (int i = 0; i < FLOOR.length; i++) {
				world.getServer().runCommand("fill " + (i * 6 - 24) + " 99 0 " + (i * 6 - 19) + " 99 70 " + FLOOR[i]);
			}
			world.getServer().runCommand("tp @a 0.3 101 -1 3 12");
			context.runOnClient(mc -> {
				Still.on = true;
				mc.options.textureFiltering().set(TextureFilteringMethod.RGSS);
				mc.options.vignette().set(true);
			});
			int before = LighterShaders.CHANGED.get();
			Packs.use(context, "pneumono-screen");
			BufferedImage normal = blocks(context, world, "normal");
			check(LighterShaders.CHANGED.get() == before, "shaders are still changed after the feature was turned off");
			Modules.FAST_DRAWING.enabled.set(true);
			int skipped = DarkEdge.skipped;
			edge(context, 0, "own-shader");
			check(DarkEdge.skipped == skipped, "the dark edge was left out, although a resource pack may show something else there");

			Packs.use(context, null);
			BufferedImage lighter = blocks(context, world, "lighter");
			int changed = LighterShaders.CHANGED.get() - before;
			context.runOnClient(mc -> mc.options.textureFiltering().set(TextureFilteringMethod.NONE));
			BufferedImage unfiltered = blocks(context, world, "unfiltered");
			PneumonoClient.LOGGER.info("Lighter shaders: {} changed, {} pixels are different, and {} without the filter", changed, different(normal, lighter), different(normal, unfiltered));
			check(changed > 0, "the shader for blocks looks different now, so nothing was changed");
			check(different(normal, unfiltered) > 10_000, "the test does not show the texture filter");
			check(different(normal, lighter) == 0, "blocks look different with the lighter shaders");
			darkEdge(context);
		} finally {
			for (Module m : Modules.ALL) m.enabled.reset();
			context.runOnClient(mc -> {
				Still.on = false;
				mc.options.textureFiltering().set(filter);
				mc.options.vignette().set(edge);
			});
		}
	}

	/** Draws the world with the shaders that the game loaded last. */
	private static BufferedImage blocks(ClientGameTestContext context, TestSingleplayerContext world, String name) {
		if (FabricLoader.getInstance().isModLoaded("vulkanmod")) context.runOnClient(mc -> loadVulkanMod());
		context.runOnClient(mc -> Chunks.redraw());
		context.waitTicks(40);
		Chunks.waitFor(world);
		context.runOnClient(mc -> Overlay.darkEdge(mc, 0)); // It is still fading after joining.
		return Pictures.take(context, "card-blocks-" + name);
	}

	/** VulkanMod loads its shaders for blocks only once, when the game starts. */
	private static void loadVulkanMod() {
		try {
			Class.forName("net.vulkanmod.render.shader.PipelineManager").getMethod("init").invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("VulkanMod changed inside, so check that its shader for blocks still gets lighter", e);
		}
	}

	private static void darkEdge(ClientGameTestContext context) {
		BufferedImage none = null;
		for (float darkness : new float[] {0, 0.003F, 0.02F, 0.5F}) {
			Modules.FAST_DRAWING.enabled.set(false);
			BufferedImage normal = edge(context, darkness, darkness + "-normal");
			Modules.FAST_DRAWING.enabled.set(true);
			int before = DarkEdge.skipped;
			BufferedImage fast = edge(context, darkness, darkness + "-fast");
			check(different(normal, fast) == 0, "the edge of the screen looks different in the brightness " + darkness);
			check(DarkEdge.skipped > before == darkness < 0.01F, "the edge of the screen in the brightness " + darkness + " was left out " + (DarkEdge.skipped - before) + " times");
			if (none == null) none = normal;
			if (darkness == 0.5F) check(different(none, normal) > 10_000, "the test does not show the dark edge");
		}
	}

	private static BufferedImage edge(ClientGameTestContext context, float darkness, String name) {
		context.runOnClient(mc -> Overlay.darkEdge(mc, darkness));
		return Pictures.take(context, "card-edge-" + name);
	}

	/** Really different, even if nobody could see it. */
	private static int different(BufferedImage a, BufferedImage b) {
		int count = 0;
		for (int y = 0; y < a.getHeight(); y++) {
			for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) count++;
		}
		return count;
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
