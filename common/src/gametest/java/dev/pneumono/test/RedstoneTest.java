package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.world.SignalMemory;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Checks that "Smoother singleplayer" leaves redstone exactly as it is. Builds random contraptions, plays with their levers, and
 * writes down every block that changes. With the feature it has to be the same blocks in the same order as without it.
 */
public final class RedstoneTest implements FabricClientGameTest {
	private static final int BUILDS = 32, ROUNDS = 2, WIDE = 9, HIGH = 5, APART = 16, BOTTOM = -50;
	/** So many ticks someone switches levers and puts blocks somewhere, and then everything has time to end. */
	private static final int BUSY = 40, ALL = 60;
	/** Redstone and what reacts to it, without what the game itself does differently every time, like items that fly around. */
	private static final String KINDS = "redstone_wire redstone_wire redstone_wire redstone_wire redstone_wire redstone_wire redstone_wire redstone_wire "
			+ "stone stone stone stone glass redstone_lamp redstone_lamp repeater comparator redstone_torch redstone_wall_torch lever redstone_block observer "
			+ "piston sticky_piston slime_block honey_block hopper note_block target trapped_chest iron_trapdoor oak_trapdoor oak_fence_gate iron_door "
			+ "powered_rail activator_rail rail copper_bulb waxed_copper_bulb lectern smooth_stone_slab oak_stairs stone_button bell lightning_rod dirt air air air";

	private static List<List<BlockState>> kinds;
	private static List<List<String>> changes;
	private static int tick;

	/** Only on the server's thread. */
	public static void changed(BlockPos pos, BlockState state) {
		if (changes == null) return;
		int x = Math.floorDiv(pos.getX() + 3, APART), z = Math.floorDiv(pos.getZ() + 3, APART);
		if (x >= 0 && x < 8 && z >= 0 && z < BUILDS / 8) changes.get(z * 8 + x).add(tick + ": " + pos.toShortString() + " " + state);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			for (String rule : new String[] {"random_tick_speed 0", "spawn_mobs false", "advance_time false", "advance_weather false"}) world.getServer().runCommand("gamerule " + rule);
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("tp @a 64 -40 32");
			context.waitTicks(40);
			kinds = Arrays.stream(KINDS.split(" ")).map(kind -> BuiltInRegistries.BLOCK.getValue(Identifier.parse(kind)).getStateDefinition().getPossibleStates().stream()
					.filter(state -> !state.toString().contains("waterlogged=true") && !state.toString().contains("extended=true")).toList()).toList();
			long compared = 0;
			for (int round = 0; round < ROUNDS; round++) {
				List<List<String>> normal = play(context, world, round, false), ours = play(context, world, round, true);
				for (int build = 0; build < BUILDS; build++) {
					compared += normal.get(build).size();
					if (!normal.get(build).equals(ours.get(build))) throw new AssertionError("round " + round + ", build " + build + ": " + firstDifference(normal.get(build), ours.get(build)));
				}
			}
			SignalMemory.check = true;
			SignalMemory.remembered = 0;
			for (int round = ROUNDS; round < ROUNDS + 2; round++) play(context, world, round, true);
			PneumonoClient.LOGGER.info("Redstone: {} changes in the same order, {} remembered answers checked", compared, SignalMemory.remembered);
			if (compared < 10_000) throw new AssertionError("only " + compared + " changes");
			boolean lets = SignalMemory.isPossible();
			if (lets == (SignalMemory.remembered < 10_000)) throw new AssertionError("remembered " + SignalMemory.remembered + " answers, and it " + (lets ? "may" : "may not") + " do so here");
			world.getServer().runOnServer(server -> Structures.check(server.overworld()));
		} finally {
			SignalMemory.check = false;
			changes = null;
			for (Module m : Modules.ALL) m.enabled.reset();
		}
	}

	private static List<List<String>> play(ClientGameTestContext context, TestSingleplayerContext world, int round, boolean on) {
		world.getServer().runOnServer(server -> {
			Modules.FAST_WORLDS.enabled.set(on);
			changes = new ArrayList<>();
			for (int i = 0; i < BUILDS; i++) changes.add(new ArrayList<>());
		});
		for (int now = 0; now < ALL; now++) {
			int step = now;
			world.getServer().runOnServer(server -> {
				tick = step;
				for (int build = 0; build < BUILDS; build++) work(server.overworld(), build, step, new Random(round * 1009L + build * 31L + step * 7919L));
			});
			context.waitTick();
		}
		return world.getServer().computeOnServer(server -> {
			List<List<String>> all = changes;
			changes = null;
			for (int build = 0; build < BUILDS; build++) {
				for (BlockPos pos : BlockPos.betweenClosed(place(build, -3, -3, -3), place(build, WIDE + 3, HIGH + 8, WIDE + 3))) {
					if (!server.overworld().getBlockState(pos).isAir()) server.overworld().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
				}
			}
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "kill @e[type=!player]");
			// What is still planned for later would hit the next contraption.
			server.overworld().getBlockTicks().clearArea(BoundingBox.fromCorners(place(0, -8, -8, -8), place(BUILDS - 1, 24, 24, 24).offset(7 * APART, 0, 0)));
			return all;
		});
	}

	private static void work(ServerLevel level, int build, int step, Random random) {
		if (step == 0 && build % 2 == 1) {
			carpet(level, build, random);
			return;
		}
		int blocks = step == 0 ? 220 : step < BUSY ? 3 : 0;
		for (int i = 0; i < blocks; i++) {
			if (step > 0 && random.nextInt(3) > 0) {
				for (int tries = 0; tries < 60; tries++) {
					BlockPos pos = place(build, random.nextInt(WIDE), random.nextInt(HIGH), random.nextInt(WIDE));
					BlockState state = level.getBlockState(pos);
					if (!(state.getBlock() instanceof LeverBlock)) continue;
					level.setBlock(pos, state.cycle(BlockStateProperties.POWERED), Block.UPDATE_ALL);
					level.updateNeighborsAt(pos, state.getBlock());
					break;
				}
			} else {
				BlockPos pos = place(build, random.nextInt(WIDE), step == 0 ? i * HIGH / blocks : random.nextInt(HIGH), random.nextInt(WIDE));
				BlockState state = any(random);
				if (state.canSurvive(level, pos)) level.setBlock(pos, state, Block.UPDATE_ALL);
			}
		}
	}

	/** Two floors full of wire, with other things in between. Here most blocks ask for the same power again and again. */
	private static void carpet(ServerLevel level, int build, Random random) {
		for (int y = 0; y < 4; y++) {
			for (int x = 0; x < WIDE; x++) for (int z = 0; z < WIDE; z++) {
				BlockPos pos = place(build, x, y, z);
				BlockState state;
				if (y == 0 || y == 2 && random.nextInt(4) == 0) state = Blocks.STONE.defaultBlockState();
				else if (y == 2) continue;
				else if (random.nextInt(10) < 7) state = Blocks.REDSTONE_WIRE.defaultBlockState();
				else if (random.nextInt(4) == 0) state = Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR);
				else state = any(random);
				if (state.canSurvive(level, pos)) level.setBlock(pos, state, Block.UPDATE_ALL);
			}
		}
	}

	private static BlockState any(Random random) {
		List<BlockState> kind = kinds.get(random.nextInt(kinds.size()));
		return kind.get(random.nextInt(kind.size()));
	}

	private static BlockPos place(int build, int x, int y, int z) {
		return new BlockPos(build % 8 * APART + x, BOTTOM + y, build / 8 * APART + z);
	}

	private static String firstDifference(List<String> normal, List<String> ours) {
		int i = 0;
		while (i < normal.size() && i < ours.size() && normal.get(i).equals(ours.get(i))) i++;
		return "change " + i + " of " + normal.size() + " is " + (i < ours.size() ? ours.get(i) : "missing") + ", not " + (i < normal.size() ? normal.get(i) : "there");
	}
}
