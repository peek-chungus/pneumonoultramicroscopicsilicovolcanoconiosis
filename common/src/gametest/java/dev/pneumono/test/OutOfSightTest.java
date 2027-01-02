package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WideView;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;

/**
 * Checks that VulkanMod doesn't draw land that is hidden behind hills, walls or under the ground, and that nothing in sight is ever missing.
 * Stands and moves around in a forest and digs holes into walls, and compares the pictures with ones that have everything on them.
 */
public final class OutOfSightTest implements FabricClientGameTest {
	private static final String SEED = "3";
	/** The test tool can't wait for more, because it wants the corners too, and the server doesn't send them. */
	private static final int DISTANCE = 6;
	private static final int PLACES = 6, HOLES = 6;
	/** Blocks per second: sneaking, walking, sprinting, flying and flying fast. */
	private static final double[] SPEEDS = {1.3, 4.3, 5.6, 10.9, 21.6};
	private static final Block[] COLORS = {Blocks.GOLD_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK, Blocks.REDSTONE_BLOCK, Blocks.LAPIS_BLOCK, Blocks.SNOW_BLOCK, Blocks.BRICKS};

	private Method hidden, part;
	private Object renderer, graph;

	/** Pictures from the same place, and how many parts of the world were drawn and left out for the first. */
	private record Pair(CompletableFuture<BufferedImage> ours, CompletableFuture<BufferedImage> all, int drawn, int hidden) {}

	@Override
	public void runTest(ClientGameTestContext context) {
		// Next to shader mods it is off.
		if (WorldLoadTest.requested() || !FabricLoader.getInstance().isModLoaded("vulkanmod") || !WideView.on()) return;
		int distance = context.computeOnClient(mc -> mc.options.renderDistance().get());
		double fade = context.computeOnClient(mc -> mc.options.chunkSectionFadeInTime().get());
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(DISTANCE);
			mc.options.chunkSectionFadeInTime().set(0.0);
			Overlay.hide(mc, true); // It counts the FPS.
		});
		Still.on = true;
		try {
			try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> settings.setSeed(SEED)).create()) {
				inAForest(context, world);
			}
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				behindWalls(context, world);
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("VulkanMod changed inside, so check that hidden land is still found and left out", e);
		} finally {
			Still.on = false;
			Sent.watcher = null;
			Modules.FULLBRIGHT.enabled.reset();
			context.runOnClient(mc -> {
				mc.smartCull = true;
				mc.options.renderDistance().set(distance);
				mc.options.chunkSectionFadeInTime().set(fade);
				Overlay.hide(mc, false);
			});
		}
	}

	private void open(ClientGameTestContext context) throws ReflectiveOperationException {
		hidden = Class.forName("dev.pneumono.client.vulkan.HiddenParts").getMethod("count");
		Class<?> type = Class.forName("net.vulkanmod.render.chunk.WorldRenderer");
		renderer = type.getMethod("getInstance").invoke(null);
		context.waitTicks(1);
		Field field = type.getDeclaredField("sectionGraph");
		field.setAccessible(true);
		graph = field.get(renderer);
		Class<?> grid = Class.forName("net.vulkanmod.render.chunk.SectionGrid");
		part = Arrays.stream(grid.getDeclaredMethods()).filter(m -> m.getName().equals("getSectionAtBlockPos") && m.getParameterTypes()[0] == BlockPos.class).findFirst().orElseThrow(() -> new NoSuchMethodException("getSectionAtBlockPos"));
		part.setAccessible(true);
	}

	/** Stands still at some places, and goes on from there at all kinds of speeds. */
	private void inAForest(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		for (String command : new String[] {"tick freeze", "gamemode spectator @a", "time set noon"}) world.getServer().runCommand(command);
		context.waitTicks(20);
		Chunks.waitFor(world);
		open(context);
		Random random = new Random(3);
		Vec3 middle = context.computeOnClient(mc -> mc.player.position());
		int drawn = 0, left = 0, movingDrawn = 0, movingLeft = 0;
		for (int i = 0; i < PLACES; i++) {
			double x = middle.x + random.nextInt(-30, 31) + random.nextDouble(), z = middle.z + random.nextInt(-30, 31) + random.nextDouble();
			float yaw = random.nextInt(360), pitch = (float) random.nextGaussian() * 15;
			double speed = SPEEDS[i % SPEEDS.length];
			int frames = 5 + random.nextInt(20);
			context.runOnClient(mc -> stand(mc, x, z, 0, 0));
			makeFaces(context, world);
			context.runOnClient(mc -> stand(mc, x, z, yaw, pitch));
			Pair standing = context.computeOnClient(mc -> {
				ready(mc);
				return pair(mc);
			});
			compare(context, standing, "standing-" + i);
			drawn += standing.drawn;
			left += standing.hidden;
			Pair moving = context.computeOnClient(mc -> {
				ready(mc);
				long start = System.nanoTime();
				for (int frame = 0; frame < frames; frame++) {
					double way = (System.nanoTime() - start) / 1e9 * speed;
					stand(mc, x - Math.sin(Math.toRadians(yaw)) * way, z + Math.cos(Math.toRadians(yaw)) * way, yaw + frame * 2, pitch);
					Frames.draw(mc);
				}
				return pair(mc);
			});
			compare(context, moving, "moving-" + i);
			movingDrawn += moving.drawn;
			movingLeft += moving.hidden;
		}
		PneumonoClient.LOGGER.info("Hidden land: {} of {} parts of the world were left out while standing still, {} of {} while moving", left, drawn + left, movingLeft, movingDrawn + movingLeft);
		if (left < (drawn + left) * 0.2 || movingLeft < (movingDrawn + movingLeft) * 0.05) throw new AssertionError("Too much hidden land gets drawn");
	}

	/** Breaks holes into walls that hide other walls. What is behind them has to be there from the first frame on that shows the hole. */
	private void behindWalls(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		world.getServer().runCommand("gamemode spectator @a");
		Modules.FULLBRIGHT.enabled.set(true); // The light in a hole comes a little later.
		context.waitTicks(20);
		context.runOnClient(mc -> {
			buildWalls(mc);
			mc.player.snapTo(8, 136, 8);
		});
		context.waitTicks(20);
		makeFaces(context, world);
		open(context);
		Random random = new Random(4);
		int left = 0, dug = 0;
		for (int i = 0; dug < HOLES; i++) {
			if (i == HOLES * 10) throw new AssertionError("Not a good test: hardly any wall was in reach");
			// Always in the same chunk, or new land arrives far away while the pictures are taken.
			double x = random.nextDouble(0.5, 15.5), y = random.nextDouble(124, 148), z = random.nextDouble(0.5, 15.5);
			float yaw = random.nextInt(360), pitch = random.nextInt(-40, 41);
			context.runOnClient(mc -> mc.player.snapTo(x, y - mc.player.getEyeHeight(), z, yaw, pitch));
			context.waitTicks(2);
			int size = random.nextInt(3);
			List<BlockPos> hole = context.computeOnClient(mc -> hole(mc, size));
			if (hole.isEmpty()) continue;
			Chunks.waitFor(world);
			dug++;
			left += dig(context, hole, null, "hole-" + dug);
			dig(context, hole, COLORS[random.nextInt(COLORS.length)].defaultBlockState(), "closed-" + dug);
		}
		PneumonoClient.LOGGER.info("Hidden land: {} parts were left out before {} holes were dug", left, dug);
		if (left < dug * 2) throw new AssertionError("Not a good test: hardly anything was hidden");
		throughWalls(context, random);
	}

	/** The game does not draw what is closer than 5 cm. So whoever is that close to a wall sees what is behind it, and nothing may be left out. */
	private void throughWalls(ClientGameTestContext context, Random random) {
		int found = 0;
		for (int i = 0; found < HOLES; i++) {
			if (i == HOLES * 10) throw new AssertionError("Not a good test: hardly any wall was in reach");
			double x = random.nextDouble(0.5, 15.5), y = random.nextDouble(124, 148), z = random.nextDouble(0.5, 15.5);
			float yaw = random.nextInt(360), pitch = random.nextInt(-40, 41);
			context.runOnClient(mc -> mc.player.snapTo(x, y - mc.player.getEyeHeight(), z, yaw, pitch));
			int left = context.computeOnClient(mc -> {
				BlockHitResult wall = wall(mc);
				if (wall.getType() != HitResult.Type.BLOCK || wall.isInside()) return -1;
				Vec3 eyes = wall.getLocation().add(wall.getDirection().getUnitVec3().scale(0.03));
				mc.player.snapTo(eyes.x, eyes.y - mc.player.getEyeHeight(), eyes.z, yaw, pitch);
				ready(mc);
				return count();
			});
			if (left > 0) throw new AssertionError(left + " parts of the world are left out with the eyes at a wall");
			if (left == 0) found++;
		}
	}

	/** VulkanMod only makes the faces of what it draws, and it can't find what is behind land without faces. So this looks around once, and everything gets drawn. */
	private static void makeFaces(ClientGameTestContext context, TestSingleplayerContext world) {
		for (int turn = 0; turn < 6; turn++) {
			float yaw = turn * 90, pitch = turn < 4 ? 0 : turn == 4 ? 90 : -90;
			context.runOnClient(mc -> {
				mc.smartCull = false;
				mc.player.snapTo(mc.player.position(), yaw, pitch);
			});
			context.waitTicks(2);
			Chunks.waitFor(world);
		}
	}

	/** Six floors that hide each other, with walls between them. */
	private static void buildWalls(Minecraft mc) {
		Random random = new Random(6);
		for (int y = 6; y <= 11; y++) {
			int floor = 2 + random.nextInt(12);
			for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
				BlockPos corner = new BlockPos(x * 16, y * 16, z * 16);
				buildWall(mc, corner, 1, floor, random);
				if (random.nextBoolean()) buildWall(mc, corner, random.nextBoolean() ? 0 : 2, 2 + random.nextInt(12), random);
			}
		}
	}

	private static void buildWall(Minecraft mc, BlockPos corner, int way, int deep, Random random) {
		BlockState color = COLORS[random.nextInt(COLORS.length)].defaultBlockState();
		for (int i = 0; i < 256; i++) {
			int a = i & 15, b = i >> 4;
			mc.level.setBlock(way == 0 ? corner.offset(deep, a, b) : way == 1 ? corner.offset(a, deep, b) : corner.offset(a, b, deep), color, 18, 0);
		}
	}

	/** The blocks of a wall around the middle of the screen. Only in one part of the world, and not at its edge, so that all of them are gone in the same frame. */
	private static List<BlockPos> hole(Minecraft mc, int size) {
		BlockHitResult hit = wall(mc);
		List<BlockPos> hole = new ArrayList<>();
		if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()) return hole;
		Direction.Axis through = hit.getDirection().getAxis();
		for (int a = -size; a <= size; a++) for (int b = -size; b <= size; b++) {
			BlockPos block = hit.getBlockPos().offset(through == Direction.Axis.X ? 0 : a, through == Direction.Axis.Y ? 0 : through == Direction.Axis.X ? a : b, through == Direction.Axis.Z ? 0 : b);
			if (inside(block.getX()) && inside(block.getY()) && inside(block.getZ()) && !mc.level.getBlockState(block).isAir()) hole.add(block);
		}
		return hole;
	}

	/** What is in the middle of the screen. */
	private static BlockHitResult wall(Minecraft mc) {
		Vec3 eyes = mc.player.getEyePosition();
		return mc.level.clip(new ClipContext(eyes, eyes.add(mc.player.getViewVector(1).scale(40)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
	}

	private static boolean inside(int place) {
		return (place & 15) > 1 && (place & 15) < 14;
	}

	/** Puts these blocks there, or takes them away. Every frame has to look as before or as after it. */
	private int dig(ClientGameTestContext context, List<BlockPos> hole, BlockState blocks, String name) {
		List<CompletableFuture<BufferedImage>> pictures = new ArrayList<>();
		int[] later = {0};
		int left = context.computeOnClient(mc -> {
			pictures.add(everything(mc));
			ready(mc);
			Object part = part(hole.getFirst()), faces = faces(part);
			Sent.watcher = () -> {
				pictures.add(Pictures.drawn(mc));
				if (faces(part) != faces) later[0]++;
			};
			for (BlockPos block : hole) mc.level.setBlock(block, blocks == null ? Blocks.AIR.defaultBlockState() : blocks, 18, 0);
			return count();
		});
		context.waitFor(mc -> later[0] > 5, 400);
		context.runOnClient(mc -> {
			Sent.watcher = null;
			pictures.add(everything(mc));
		});
		context.waitFor(mc -> pictures.stream().allMatch(CompletableFuture::isDone), 400);
		BufferedImage before = pictures.getFirst().join(), after = pictures.getLast().join();
		boolean changed = false;
		for (int i = 1; i < pictures.size() - 1; i++) {
			BufferedImage picture = pictures.get(i).join();
			if (!changed && same(before, picture)) continue;
			changed = true; // And it stays that way.
			if (same(after, picture)) continue;
			Pictures.save(before, "out-of-sight-" + name + "-before");
			Pictures.save(picture, "out-of-sight-" + name + "-picture-" + i);
			Pictures.save(after, "out-of-sight-" + name + "-after");
			throw new AssertionError("Picture " + i + " of " + name + " is neither as before nor as after the change");
		}
		return left;
	}

	private Object part(BlockPos place) {
		try {
			Field grid = renderer.getClass().getDeclaredField("sectionGrid");
			grid.setAccessible(true);
			return part.invoke(grid.get(renderer), place);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Object faces(Object part) {
		try {
			return part.getClass().getMethod("getCompiledSection").invoke(part);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Feet on the ground, or on top of the trees. */
	private static void stand(Minecraft mc, double x, double z, float yaw, float pitch) {
		mc.player.snapTo(x, mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z, yaw, pitch);
	}

	/** Draws a few frames, until the client had time to look around from here. */
	private void ready(Minecraft mc) {
		mc.smartCull = true;
		for (int i = 0; i < 6; i++) {
			Frames.draw(mc);
			LockSupport.parkNanos(20_000_000);
		}
	}

	private Pair pair(Minecraft mc) {
		Frames.draw(mc);
		int drawn = drawn(), left = count();
		CompletableFuture<BufferedImage> ours = Pictures.drawn(mc);
		return new Pair(ours, everything(mc), drawn, left);
	}

	/** Has VulkanMod draw all land in front of the eyes, no matter what is before it. It has another search for that, which leaves nothing out. */
	private CompletableFuture<BufferedImage> everything(Minecraft mc) {
		mc.smartCull = false;
		Frames.draw(mc);
		if (count() > 0) throw new AssertionError("Not a good test: " + count() + " parts of the world are left out of the picture that should have all of them");
		CompletableFuture<BufferedImage> all = Pictures.drawn(mc);
		mc.smartCull = true;
		return all;
	}

	private int count() {
		try {
			return (int) hidden.invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private int drawn() {
		try {
			int parts = 0;
			Object areas = graph.getClass().getMethod("getChunkAreaQueue").invoke(graph);
			for (Iterator<?> all = (Iterator<?>) areas.getClass().getMethod("iterator").invoke(areas); all.hasNext(); ) {
				Object area = all.next(), queue = area.getClass().getField("sectionQueue").get(area);
				parts += (int) queue.getClass().getMethod("size").invoke(queue);
			}
			return parts;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/**
	 * Where two parts of the world meet, VulkanMod's land has cracks that are much thinner than a pixel. Now and then, a pixel shows what
	 * is behind them. That is the sky if the land there is left out.
	 */
	private static boolean same(BufferedImage a, BufferedImage b) {
		return Pictures.differences(a, b) < 4;
	}

	private static void compare(ClientGameTestContext context, Pair pair, String name) {
		// VulkanMod's own search has gaps too, when the eyes are half in the ground.
		if (pair.hidden == 0) return;
		context.waitFor(mc -> pair.ours.isDone() && pair.all.isDone(), 200);
		if (same(pair.ours.join(), pair.all.join())) return;
		Pictures.save(pair.ours.join(), "out-of-sight-" + name + "-ours");
		Pictures.save(pair.all.join(), "out-of-sight-" + name + "-all");
		throw new AssertionError("Something is missing in picture " + name + ", with " + pair.drawn + " parts of the world drawn and " + pair.hidden + " left out");
	}
}
