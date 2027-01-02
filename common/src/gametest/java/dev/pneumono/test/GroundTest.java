package dev.pneumono.test;

import dev.pneumono.client.Modules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Our client skips the sky and boxes of nothing but rock when it makes the ground, and asks only those rules for grass, sand and so on
 * that can matter. All blocks have to stay the same, in every kind of world and with every mix of biomes.
 */
public final class GroundTest implements FabricClientGameTest {
	private static final int CHUNKS = 60, FORMULAS = 3;
	/** The badlands and the frozen oceans build something on top of the ground. */
	private static final List<ResourceKey<Biome>> PLACES = List.of(Biomes.PLAINS, Biomes.ERODED_BADLANDS, Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN);

	/** Which biome is where: in every cube of this size it is another one of the list. In layers, they take turns from the bottom to the top. */
	record Mix(List<? extends Holder<Biome>> biomes, int size, boolean layers) {
		Mix(List<? extends Holder<Biome>> biomes, int size) {
			this(biomes, size, false);
		}

		Holder<Biome> at(int blockX, int blockY, int blockZ) {
			if (layers) return biomes.get(Math.floorMod(Math.floorDiv(blockY, size), biomes.size()));
			int cube = (Math.floorDiv(blockX, size) * 31 + Math.floorDiv(blockY, size)) * 31 + Math.floorDiv(blockZ, size);
			return biomes.get(Math.floorMod(cube * 0x9E3779B9 >> 16, biomes.size()));
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		List<String> problems = new ArrayList<>();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runOnServer(server -> {
				server.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).listElements().forEach(settings -> compare(server, settings.key().identifier().getPath(), settings, CHUNKS, problems));
				GroundMaker.strangeWorlds(server).forEach((name, settings) -> compare(server, name, Holder.direct(settings), CHUNKS / 2, problems));
				problems.addAll(OreMaker.problems(server));
			});
		} finally {
			Modules.FAST_WORLD_LOAD.enabled.reset();
		}
		problems.addAll(GroundMaker.problems());
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	private static void compare(MinecraftServer server, String name, Holder<NoiseGeneratorSettings> settings, int chunks, List<String> problems) {
		var biomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
		List<Mix> places = PLACES.stream().map(biome -> new Mix(List.of(biomes.getOrThrow(biome)), 1)).toList();
		List<Holder.Reference<Biome>> all = biomes.listElements().toList();
		GroundMaker usual = new GroundMaker(server, settings, 5, 0);
		Random random = new Random(7);
		long[] nanos = new long[2], heights = new long[2];
		int different = 0, timed = 0, x = 0, z = 0;
		for (int n = 0; n < chunks; n++) {
			// Some of them close to the middle, where the End is not empty
			int far = n % 3 == 0 ? 8 : 100_000;
			// And some next to the last one, because ours remembers how high the land around a chunk is
			boolean neighbour = n % 4 == 3;
			x = neighbour ? x + random.nextInt(-1, 2) : random.nextInt(-far, far);
			z = neighbour ? z + random.nextInt(-1, 2) : random.nextInt(-far, far);
			ChunkPos place = new ChunkPos(x, z);
			// Other seeds, in worlds that are higher and deeper than their land, or cut it off
			GroundMaker maker = n % 10 == 0 ? new GroundMaker(server, settings, random.nextLong(), n % 20 == 0 ? 64 : -32) : usual;
			List<StructureStart> buildings = n % 5 == 0 ? buildings(server, random, place) : List.of();
			boolean time = n % 5 == 1 || n % 5 == 2;
			Mix mix = n % 10 == 0 ? places.get((n / 10 + 1) % places.size())
					: time ? places.get(n / 2 % places.size())
					// The pillars of the badlands start at the land, however low it is, and go through other biomes on their way up
					: n % 5 == 3 ? new Mix(List.of(biomes.getOrThrow(Biomes.ERODED_BADLANDS), all.get(random.nextInt(all.size()))), 40, true)
					: new Mix(random.ints(random.nextInt(2, 6), 0, all.size()).mapToObj(all::get).toList(), 4 << random.nextInt(3));
			time &= n >= chunks / 3;
			if (time) timed++;
			ChunkAccess[] made = new ChunkAccess[2];
			List<?>[] formulas = new List[2];
			List<List<double[]>> corners = new ArrayList<>(Arrays.asList(null, null));
			for (int turn = 0; turn < 2; turn++) {
				int fast = (turn + n) % 2;
				Modules.FAST_WORLD_LOAD.enabled.set(fast == 1);
				made[fast] = maker.make(place, buildings, mix);
				if (time) nanos[fast] += maker.nanos;
				heights[fast] += maker.workedOut(place);
				if (n < FORMULAS) formulas[fast] = maker.formulas(place);
				if (n % 4 == 0) corners.set(fast, maker.corners(place));
			}
			if (n % 4 == 0) compareCorners(name + ", chunk " + place, corners.getFirst(), corners.getLast(), problems);
			if (n < FORMULAS && !formulas[0].equals(formulas[1])) problems.add(name + ", chunk " + place + ": another formula, " + formulas[1] + " instead of " + formulas[0]);
			List<String> wrong = differences(made[0], made[1]);
			if (wrong.isEmpty()) continue;
			different++;
			problems.add(name + ", chunk " + place + " with " + mix.biomes.stream().map(biome -> biome.unwrapKey().orElseThrow().identifier().getPath()).toList() + ": " + wrong.size() + " differences, the first one is " + wrong.getFirst());
		}
		System.out.printf("Ground of %s: %d of %d chunks are different. The game works out %d layers in %.2f ms, ours %d in %.2f ms%n",
				name, different, chunks, heights[0] / chunks, nanos[0] / 1e6 / timed, heights[1] / chunks, nanos[1] / 1e6 / timed);
		if (name.equals("overworld") && heights[1] > heights[0] * 0.8) problems.add("The sky above the overworld gets worked out");
	}

	/** Every number has to be the same down to the last bit, also where that makes no difference for the blocks. Ours end where the sky starts. */
	private static void compareCorners(String name, List<double[]> game, List<double[]> ours, List<String> problems) {
		if (game.size() != ours.size()) problems.add(name + ": " + ours.size() + " columns of corners instead of " + game.size());
		int different = 0;
		String first = null;
		for (int n = 0; n < Math.min(game.size(), ours.size()); n++) {
			for (int y = 0; y < ours.get(n).length; y++) {
				double expected = game.get(n)[y], number = ours.get(n)[y];
				if (expected == number || Double.isNaN(expected) && Double.isNaN(number)) continue;
				if (different++ == 0) first = number + " instead of " + expected + " in layer " + y + " of column " + n;
			}
		}
		if (different > 0) problems.add(name + ": " + different + " corners have another number, the first one " + first);
	}

	private static List<StructureStart> buildings(MinecraftServer server, Random random, ChunkPos place) {
		List<StructureStart> buildings = new ArrayList<>();
		for (int i = random.nextInt(1, 4); i > 0; i--) {
			var kind = TerrainAdjustment.values()[random.nextInt(1, TerrainAdjustment.values().length)];
			Structure structure = server.registryAccess().lookupOrThrow(Registries.STRUCTURE).stream().filter(it -> it.terrainAdaptation() == kind).findFirst().orElseThrow();
			List<StructurePiece> pieces = new ArrayList<>();
			for (int n = random.nextInt(1, 4); n > 0; n--) {
				BlockPos corner = somewhere(random, place);
				BoundingBox box = new BoundingBox(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + random.nextInt(2, 14), corner.getY() + random.nextInt(2, 14), corner.getZ() + random.nextInt(2, 14));
				pieces.add(random.nextInt(3) == 0 ? new Piece(box) : villagePiece(random, place, corner, box));
			}
			buildings.add(new StructureStart(structure, place, 0, new PiecesContainer(pieces)));
		}
		return buildings;
	}

	private static BlockPos somewhere(Random random, ChunkPos place) {
		return place.getBlockAt(random.nextInt(-10, 20), random.nextInt(-40, 160), random.nextInt(-10, 20));
	}

	/** A house or a street. The land also changes where two of them meet. */
	private static StructurePiece villagePiece(Random random, ChunkPos place, BlockPos corner, BoundingBox box) {
		var kind = StructureTemplatePool.Projection.values()[random.nextInt(StructureTemplatePool.Projection.values().length)];
		var piece = new PoolElementStructurePiece(null, StructurePoolElement.single("any").apply(kind), corner, random.nextInt(-3, 6), Rotation.NONE, box, LiquidSettings.APPLY_WATERLOGGING);
		for (int i = random.nextInt(4); i > 0; i--) {
			BlockPos meets = somewhere(random, place);
			piece.addJunction(new JigsawJunction(meets.getX(), meets.getY(), meets.getZ(), random.nextInt(-2, 3), kind));
		}
		return piece;
	}

	private static final class Piece extends StructurePiece {
		Piece(BoundingBox box) {
			super(StructurePieceType.IGLOO, 0, box);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pos) {}
	}

	/** How many blocks are not air, and how many may do something on their own. Without that, grass wouldn't grow and lava wouldn't flow. */
	static String counts(LevelChunkSection cube) {
		return Arrays.stream(LevelChunkSection.class.getDeclaredFields()).filter(field -> field.getType() == short.class && !Modifier.isStatic(field.getModifiers())).map(field -> {
			try {
				field.setAccessible(true);
				return field.getShort(cube);
			} catch (IllegalAccessException e) {
				throw new AssertionError(e);
			}
		}).toList().toString();
	}

	private static List<String> differences(ChunkAccess game, ChunkAccess ours) {
		List<String> different = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(game.getPos().getWorldPosition().atY(game.getMinY()), game.getPos().getWorldPosition().offset(15, 0, 15).atY(game.getMaxY()))) {
			if (game.getBlockState(pos) != ours.getBlockState(pos)) different.add(ours.getBlockState(pos) + " instead of " + game.getBlockState(pos) + " at " + pos);
		}
		if (game.getHeightmaps().size() != ours.getHeightmaps().size()) different.add("the number of height maps");
		for (var map : game.getHeightmaps()) if (!Arrays.equals(map.getValue().getRawData(), ours.getOrCreateHeightmapUnprimed(map.getKey()).getRawData())) different.add("the height map " + map.getKey());
		for (int n = 0; n < game.getSectionsCount(); n++) {
			String expected = counts(game.getSection(n)), counts = counts(ours.getSection(n));
			if (!expected.equals(counts)) different.add("the blocks in cube " + n + " are counted as " + counts + " instead of " + expected);
		}
		if (!Arrays.toString(game.getPostProcessing()).equals(Arrays.toString(ours.getPostProcessing()))) different.add("the blocks that get a look later: " + Arrays.toString(ours.getPostProcessing()) + " instead of " + Arrays.toString(game.getPostProcessing()));
		return different;
	}
}
