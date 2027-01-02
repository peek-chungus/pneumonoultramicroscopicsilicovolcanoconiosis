package dev.pneumono.test;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.start.ClassesAhead;
import dev.pneumono.client.start.FullSpeed;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What "Quick start" does before the title screen: it has to help, and the game has to end up the same. */
public final class StartTest implements FabricClientGameTest {
	private static final Pattern RESULT = Pattern.compile("loaded (\\d+) classes .* (\\d+) not found, (\\d+) changed by mods, (\\d+) left out");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.special()) return;
		if (Runtime.getRuntime().availableProcessors() > 2) {
			context.waitFor(mc -> ClassesAhead.result() != null, 800);
			String result = ClassesAhead.result();
			PneumonoClient.LOGGER.info("Start: {}", result);
			Matcher m = RESULT.matcher(result);
			check(m.matches() && Integer.parseInt(m.group(1)) > 3000, "hardly any classes were loaded ahead of time, so the list is out of date: " + result);
			check(Integer.parseInt(m.group(2)) < 100, "many listed classes are gone, so make the lists again with tools/start_classes.py: " + result);
		}
		if ("again".equals(WorldLoadTest.START)) archive();
		else newInstall();
		fullSpeed(context);
		context.runOnClient(mc -> walls());
		context.runOnClient(mc -> {
			for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
				for (Direction side : Direction.values()) {
					for (SupportType type : SupportType.values()) {
						check(state.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, side, type) == type.isSupporting(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, side),
								"the " + side + " side of " + state + " is wrong for " + type);
					}
				}
			}
		});
	}

	/** What the game starts with when there are no saved options. */
	private static void newInstall() {
		String wanted = PneumonoClient.BASELINE ? "GUI scale 0, FPS limit 120, VSync true" : "GUI scale 3, FPS limit 260, VSync false";
		check(wanted.equals(OtherMod.startedWith), "a new install starts with " + OtherMod.startedWith);
	}

	/** All kinds of wall share their shapes, which have to be the ones that the game puts together for each of them. */
	private static void walls() {
		BlockGetter nothing = EmptyBlockGetter.INSTANCE;
		int walls = 0;
		for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
			if (state.getBlock().getClass() != WallBlock.class) continue;
			walls++;
			VoxelShape shape = wall(state, 16, 14), collision = wall(state, 24, 24);
			check(!Shapes.joinIsNotEmpty(shape, state.getShape(nothing, BlockPos.ZERO), BooleanOp.NOT_SAME), state + " has the wrong shape");
			check(!Shapes.joinIsNotEmpty(collision, state.getCollisionShape(nothing, BlockPos.ZERO), BooleanOp.NOT_SAME), state + " has the wrong shape to walk into");
			BlockState other = Blocks.BRICK_WALL.withPropertiesOf(state);
			check(state.getShape(nothing, BlockPos.ZERO) == other.getShape(nothing, BlockPos.ZERO), "the shape of " + state + " was worked out more than once");
		}
		check(walls > 324 * 10, "only " + walls + " states of walls");
	}

	private static VoxelShape wall(BlockState state, double post, double low) {
		VoxelShape shape = state.getValue(BlockStateProperties.UP) ? Block.box(4, 0, 4, 12, post, 12) : Shapes.empty();
		VoxelShape[] parts = {side(state.getValue(BlockStateProperties.NORTH_WALL), post, low, 5, 0, 11, 11), side(state.getValue(BlockStateProperties.EAST_WALL), post, low, 5, 5, 16, 11),
				side(state.getValue(BlockStateProperties.SOUTH_WALL), post, low, 5, 5, 11, 16), side(state.getValue(BlockStateProperties.WEST_WALL), post, low, 0, 5, 11, 11)};
		for (VoxelShape part : parts) shape = Shapes.or(shape, part);
		return shape;
	}

	private static VoxelShape side(WallSide side, double tall, double low, double x1, double z1, double x2, double z2) {
		return side == WallSide.NONE ? Shapes.empty() : Block.box(x1, 0, z1, x2, side == WallSide.LOW ? low : tall, z2);
	}

	/** Windows is only asked for full speed while the game loads something, and loading the resource packs again brings the loading screen back. */
	private static void fullSpeed(ClientGameTestContext context) {
		context.waitFor(mc -> !Game.loading(), 1200);
		context.waitTicks(2);
		context.runOnClient(mc -> check(!FullSpeed.asked(), "the game is ready, but still asks for full speed"));
		CompletableFuture<?> reload = context.computeOnClient(Minecraft::reloadResourcePacks);
		context.waitFor(mc -> Game.loading() && FullSpeed.asked(), 100);
		context.waitFor(mc -> reload.isDone() && !Game.loading() && !FullSpeed.asked(), 6000);
	}

	/** The first start had Java make an archive of all classes. This one has to get the game's classes from it. */
	private static void archive() {
		int all = 0, archived = 0;
		try {
			for (String line : Files.readAllLines(Path.of("class-load.txt"))) {
				if (!line.startsWith("net.minecraft.") || line.contains("/0x")) continue;
				all++;
				if (line.contains("source: shared objects file")) archived++;
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		PneumonoClient.LOGGER.info("Start: Java had {} of {} classes of the game in its archive", archived, all);
		check(all > 5000 && archived > all * 0.95, "Java took only " + archived + " of " + all + " classes from its archive");
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
