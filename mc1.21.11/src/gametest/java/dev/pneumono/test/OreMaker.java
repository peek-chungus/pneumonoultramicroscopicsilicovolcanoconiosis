package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Ores;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.structure.templatesystem.AlwaysTrueTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RandomBlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Puts clumps of ore of all kinds into the same land twice, the way our client does it and the way the game does. */
final class OreMaker {
	private static final int LANDS = 60, CLUMPS = 60, CHUNKS = 40;
	private static final List<Block> ROCK = List.of(Blocks.STONE, Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.GRANITE, Blocks.DIRT, Blocks.AIR, Blocks.CAVE_AIR, Blocks.WATER, Blocks.NETHERRACK, Blocks.GRASS_BLOCK);
	private static final List<Block> ORES = List.of(Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.DIRT, Blocks.GRAVEL, Blocks.INFESTED_STONE, Blocks.AIR, Blocks.LAVA, Blocks.STONE);

	private OreMaker() {}

	/** Three by three chunks, and what the game needs to put something into them. */
	private record Land(List<ProtoChunk> chunks, WorldGenRegion region) {
		static Land random(ServerLevel level, ChunkPos middle, long seed) {
			Random random = new Random(seed);
			return of(level, middle, place -> chunk(level, place, random));
		}

		/** The ground of the overworld, with caves. */
		static Land real(ServerLevel level, ChunkPos middle, GroundMaker maker, GroundTest.Mix biomes) {
			return of(level, middle, place -> maker.make(place, List.of(), biomes));
		}

		private static Land of(ServerLevel level, ChunkPos middle, Function<ChunkPos, ProtoChunk> maker) {
			List<ProtoChunk> chunks = IntStream.range(0, 9).mapToObj(n -> maker.apply(new ChunkPos(middle.x + n / 3 - 1, middle.z + n % 3 - 1))).toList();
			for (ProtoChunk chunk : chunks) chunk.setPersistedStatus(ChunkStatus.CARVERS);
			var holders = StaticCache2D.<GenerationChunkHolder>create(middle.x, middle.z, 1, (x, z) -> new Holder(chunks.get((x - middle.x + 1) * 3 + z - middle.z + 1)));
			return new Land(chunks, new WorldGenRegion(level, holders, ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES), chunks.get(4)));
		}

		/** Rock with holes, and nothing above it. */
		private static ProtoChunk chunk(ServerLevel level, ChunkPos place, Random random) {
			ProtoChunk chunk = new ProtoChunk(place, UpgradeData.EMPTY, level, PalettedContainerFactory.create(level.registryAccess()), null);
			int top = random.nextInt(-80, 330), kinds = random.nextInt(1, 6);
			List<BlockState> rock = random.ints(kinds, 0, ROCK.size()).mapToObj(n -> ROCK.get(n).defaultBlockState()).toList();
			for (int y = level.getMinY(); y <= Math.min(top, level.getMaxY()); y++) {
				BlockState layer = rock.get(random.nextInt(kinds));
				for (int n = 0; n < 256; n++) {
					BlockState state = random.nextInt(4) == 0 ? rock.get(random.nextInt(kinds)) : layer;
					chunk.getSection(chunk.getSectionIndex(y)).setBlockState(n & 15, y & 15, n >> 4, state, false);
				}
			}
			return chunk;
		}
	}

	private static final class Holder extends GenerationChunkHolder {
		private final ChunkAccess chunk;

		Holder(ChunkAccess chunk) {
			super(chunk.getPos());
			this.chunk = chunk;
		}

		@Override
		public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus status) {
			return chunk;
		}

		@Override
		protected void addSaveDependency(CompletableFuture<?> any) {}

		@Override
		public int getTicketLevel() {
			return 0;
		}

		@Override
		public int getQueueLevel() {
			return 0;
		}
	}

	private static OreConfiguration ore(Random random) {
		List<OreConfiguration.TargetBlockState> kinds = new ArrayList<>();
		for (int i = random.nextInt(1, 4); i > 0; i--) {
			Block rock = ROCK.get(random.nextInt(ROCK.size()));
			RuleTest rule = switch (random.nextInt(12)) {
				case 0 -> new BlockMatchTest(rock);
				case 1 -> new BlockStateMatchTest(rock.defaultBlockState());
				case 2 -> AlwaysTrueTest.INSTANCE;
				case 3 -> new RandomBlockMatchTest(rock, 0.5F);
				case 4, 5, 6 -> new TagMatchTest(BlockTags.DEEPSLATE_ORE_REPLACEABLES);
				default -> new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES);
			};
			kinds.add(OreConfiguration.target(rule, ORES.get(random.nextInt(ORES.size())).defaultBlockState()));
		}
		return new OreConfiguration(kinds, random.nextInt(3) == 0 ? random.nextInt(65) : random.nextInt(34), random.nextInt(2) == 0 ? 0 : random.nextInt(3) == 0 ? 1 : random.nextFloat());
	}

	static List<String> problems(MinecraftServer server) {
		List<String> problems = new ArrayList<>();
		ServerLevel level = server.overworld();
		Random random = new Random(12);
		long[] nanos = new long[2];
		int ours = 0, changed = 0;
		for (int n = 0; n < LANDS; n++) {
			ChunkPos middle = new ChunkPos(random.nextInt(-1_800_000, 1_800_000), random.nextInt(-1_800_000, 1_800_000));
			long seed = random.nextLong();
			List<Land> lands = List.of(Land.random(level, middle, seed), Land.random(level, middle, seed));
			for (int i = 0; i < CLUMPS; i++) {
				OreConfiguration ore = ore(random);
				BlockPos pos = middle.getBlockAt(random.nextInt(16), random.nextInt(level.getMinY() - 10, level.getMaxY() + 10), random.nextInt(16));
				long numbers = random.nextLong();
				List<Object> results = new ArrayList<>(List.of(0, 0));
				for (int turn = 0; turn < 2; turn++) {
					int fast = (turn + i) % 2;
					Modules.FAST_WORLD_LOAD.enabled.set(fast == 1);
					if (fast == 1 && Ores.canPlace((OreFeature) Feature.ORE, lands.get(1).region, ore)) ours++;
					RandomSource source = new WorldgenRandom(new XoroshiroRandomSource(numbers));
					long start = System.nanoTime();
					boolean placed = Feature.ORE.place(ore, lands.get(fast).region, level.getChunkSource().getGenerator(), source, pos);
					if (n >= LANDS / 2) nanos[fast] += System.nanoTime() - start;
					// The next plant takes the next random number
					results.set(fast, placed + ", " + source.nextLong());
					if (fast == 0 && placed) changed++;
				}
				if (!results.getFirst().equals(results.getLast())) problems.add("Clump " + i + " of land " + n + ": " + results.getLast() + " instead of " + results.getFirst());
			}
			compare("Ores in land " + n, lands, problems);
		}
		int clumps = LANDS * CLUMPS;
		System.out.printf("Ores: %d clumps, %d of them in our own way, and %d changed something. The game takes %.1f us, ours %.1f us%n", clumps, ours, changed, nanos[0] * 2 / 1e3 / clumps, nanos[1] * 2 / 1e3 / clumps);
		if (ours < clumps / 2 || changed < clumps / 4) problems.add("Too few clumps to tell: " + ours + " in our own way, and " + changed + " that change something");
		realOnes(server, problems);
		return problems.subList(0, Math.min(problems.size(), 20));
	}

	/** Every kind of ore in the game, at the heights where the game puts them, and as many as in a chunk. */
	private static void realOnes(MinecraftServer server, List<String> problems) {
		ServerLevel level = server.overworld();
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		List<PlacedFeature> ores = server.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).stream().filter(it -> it.feature().value().feature() == Feature.ORE).toList();
		GroundMaker maker = new GroundMaker(server, server.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD), 3, 0);
		var plains = new GroundTest.Mix(List.of(server.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS)), 1);
		Random random = new Random(5);
		long[] nanos = new long[2];
		int clumps = 0;
		for (int n = 0; n < CHUNKS; n++) {
			ChunkPos middle = new ChunkPos(random.nextInt(-1_800_000, 1_800_000), random.nextInt(-1_800_000, 1_800_000));
			List<Land> lands = List.of(Land.real(level, middle, maker, plains), Land.real(level, middle, maker, plains));
			long numbers = random.nextLong();
			for (int turn = 0; turn < 2; turn++) {
				int fast = (turn + n) % 2;
				Modules.FAST_WORLD_LOAD.enabled.set(fast == 1);
				RandomSource source = new WorldgenRandom(new XoroshiroRandomSource(numbers));
				var context = new PlacementContext(lands.get(fast).region, generator, Optional.empty());
				for (PlacedFeature ore : ores) {
					Stream<BlockPos> places = Stream.of(middle.getWorldPosition());
					for (PlacementModifier next : ore.placement()) if (!(next instanceof BiomeFilter)) places = places.flatMap(place -> next.getPositions(context, source, place));
					List<BlockPos> all = places.toList();
					if (n >= CHUNKS / 2 && fast == 0) clumps += all.size();
					long start = System.nanoTime();
					for (BlockPos place : all) ore.feature().value().place(lands.get(fast).region, generator, source, place);
					if (n >= CHUNKS / 2) nanos[fast] += System.nanoTime() - start;
				}
			}
			compare("Real ores in land " + n, lands, problems);
		}
		System.out.printf("Real ores: %d clumps of %d kinds in %d chunks. The game takes %.2f us for one, ours %.2f us%n", clumps, ores.size(), CHUNKS - CHUNKS / 2, nanos[0] / 1e3 / clumps, nanos[1] / 1e3 / clumps);
	}

	private static void compare(String name, List<Land> lands, List<String> problems) {
		for (int n = 0; n < 9; n++) {
			String wrong = difference(lands.getFirst().chunks.get(n), lands.getLast().chunks.get(n));
			if (wrong != null) problems.add(name + ", chunk " + n + ": " + wrong);
		}
	}

	private static String difference(ProtoChunk game, ProtoChunk ours) {
		for (int n = 0; n < game.getSectionsCount(); n++) {
			LevelChunkSection right = game.getSection(n), other = ours.getSection(n);
			for (int i = 0; i < 4096; i++) {
				BlockState expected = right.getBlockState(i & 15, i >> 8, i >> 4 & 15), state = other.getBlockState(i & 15, i >> 8, i >> 4 & 15);
				if (expected != state) return state + " instead of " + expected + " in cube " + n;
			}
			if (!GroundTest.counts(right).equals(GroundTest.counts(other))) return "the blocks in cube " + n + " are counted as " + GroundTest.counts(other) + " instead of " + GroundTest.counts(right);
		}
		return null;
	}
}
