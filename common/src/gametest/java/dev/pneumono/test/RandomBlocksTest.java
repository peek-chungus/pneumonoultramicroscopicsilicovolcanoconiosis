package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.RandomBlocks;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.attribute.EnvironmentAttributes;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Checks that torches, leaves, water, lava and the air of some biomes make as many particles with "Faster drawing" as in the game, with less work. */
public final class RandomBlocksTest implements FabricClientGameTest {
	private static final int TICKS = 4000, PLACES = 200;
	/** What was made, by kind. Null while nobody counts. */
	private static Map<ParticleType<?>, Integer> made;
	public static int water;

	/** Whether this particle was counted. */
	public static boolean count(ParticleType<?> particle) {
		if (made == null || !Minecraft.getInstance().isSameThread()) return false;
		made.merge(particle, 1, Integer::sum);
		return true;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			for (String command : new String[] {
					"gamemode spectator @a", "tp @a 0 -50 0", "tick freeze",
					// Torches, water that drips through leaves, lava, and a forest with spores in the air.
					"fill -20 -60 -20 20 -60 -1 torch", "fill -20 -50 -20 20 -50 20 oak_leaves[persistent=true]", "fill -20 -49 -20 20 -49 20 water",
					"fill -20 -61 1 20 -61 20 lava", "fillbiome 16 -64 -32 40 -40 -1 crimson_forest", "fillbiome 16 -64 0 40 -40 32 crimson_forest"}) world.getServer().runCommand(command);
			context.waitTicks(20);
			context.runOnClient(RandomBlocksTest::sameParticles);
			context.runOnClient(RandomBlocksTest::sameAir);
			context.runOnClient(RandomBlocksTest::lessWork);
		} finally {
			for (Module m : Modules.ALL) m.enabled.reset();
		}
	}

	private static void sameParticles(Minecraft mc) {
		Map<ParticleType<?>, Integer> game = new HashMap<>(), ours = new HashMap<>();
		for (int tick = 0; tick < TICKS; tick++) {
			boolean on = tick / 10 % 2 == 1;
			Modules.FAST_DRAWING.enabled.set(on);
			made = on ? ours : game;
			mc.level.animateTick(0, -50, 0);
		}
		made = null;
		StringBuilder text = new StringBuilder();
		int kinds = 0;
		for (ParticleType<?> kind : game.keySet()) {
			int a = game.get(kind), b = ours.getOrDefault(kind, 0);
			String name = BuiltInRegistries.PARTICLE_TYPE.getKey(kind).getPath();
			text.append(' ').append(name).append(' ').append(a).append('/').append(b);
			// Chance alone never makes such a difference.
			if (Math.abs(a - b) > 6 * Math.sqrt(a + b)) throw new AssertionError(name + ": the game makes " + a + ", we make " + b);
			if (a > 100) kinds++;
		}
		PneumonoClient.LOGGER.info("Random blocks: particles of the game/ours{}", text);
		if (kinds < 6 || !game.keySet().containsAll(ours.keySet())) throw new AssertionError("too few kinds of particles, or others than in the game: " + text);
	}

	/** Where we say that the air is clear, the game may not find a particle in it. */
	private static void sameAir(Minecraft mc) {
		Modules.FAST_DRAWING.enabled.set(true);
		Random random = new Random(7);
		int clear = 0, spores = 0;
		for (int i = 0; i < PLACES; i++) {
			int x = random.nextInt(101) - 50, y = random.nextInt(140) - 90, z = random.nextInt(101) - 50;
			RandomBlocks.start(mc.level, x, y, z);
			boolean said = RandomBlocks.clear();
			RandomBlocks.end();
			boolean found = spores(mc.level, x, y, z);
			if (found && said) throw new AssertionError("there are spores around " + x + ", " + y + ", " + z);
			if (said) clear++;
			if (found) spores++;
		}
		PneumonoClient.LOGGER.info("Random blocks: the air is clear in {} of {} places, and full of spores in {}", clear, PLACES, spores);
		// Places at the edge are counted as if they had spores, but not many.
		if (clear < PLACES / 4 || spores < PLACES / 4 || clear + spores < PLACES * 3 / 4) throw new AssertionError("clear in " + clear + " places, spores in " + spores);
	}

	/** The game picks blocks up to 31 away. Biomes are made of cubes of 4 blocks. */
	private static boolean spores(ClientLevel level, int x, int y, int z) {
		BlockPos.MutableBlockPos place = new BlockPos.MutableBlockPos();
		for (int i = -31; i <= 31; i += 2) {
			for (int j = -31; j <= 31; j += 2) {
				for (int k = -31; k <= 31; k += 2) if (!level.environmentAttributes().getValue(EnvironmentAttributes.AMBIENT_PARTICLES, place.set(x + i, y + j, z + k)).isEmpty()) return true;
			}
		}
		return false;
	}

	/** In a place with nothing but air. */
	private static void lessWork(Minecraft mc) {
		ClientLevel level = mc.level;
		for (boolean on : new boolean[] {false, true}) {
			Modules.FAST_DRAWING.enabled.set(on);
			level.getRandom().setSeed(5);
			long first = level.getRandom().nextLong();
			level.getRandom().setSeed(5);
			water = 0;
			level.animateTick(0, 250, 0);
			boolean asked = level.getRandom().nextLong() != first;
			if (asked == on || (water == 0) != on) throw new AssertionError((on ? "with" : "without") + " the feature: the slow random numbers were " + (asked ? "" : "not ") + "used, and it asked for water " + water + " times");
		}
	}
}
