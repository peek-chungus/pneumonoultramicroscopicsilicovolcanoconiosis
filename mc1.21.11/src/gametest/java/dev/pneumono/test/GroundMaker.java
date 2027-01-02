package dev.pneumono.test;

import com.mojang.serialization.MapCodec;
import dev.pneumono.client.platform.CaveWater;
import dev.pneumono.client.platform.Ground;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

/** Makes the ground of single chunks, with no world around them. */
final class GroundMaker {
	private final NoiseBasedChunkGenerator generator;
	private final NoiseGeneratorSettings settings;
	private final long seed;
	private final RandomState random;
	private final LevelHeightAccessor height;
	private final PalettedContainerFactory containers;
	private final Registry<Biome> biomes;
	/** How long the last one took. */
	long nanos;

	/** @param room between the land and the top and the bottom of the world */
	GroundMaker(MinecraftServer server, Holder<NoiseGeneratorSettings> settings, long seed, int room) {
		this(server, settings, new FixedBiomeSource(server.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS)), seed, room);
	}

	GroundMaker(MinecraftServer server, Holder<NoiseGeneratorSettings> settings, BiomeSource source, long seed, int room) {
		this.settings = settings.value();
		this.seed = seed;
		biomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
		generator = new NoiseBasedChunkGenerator(source, settings);
		random = RandomState.create(this.settings, server.registryAccess().lookupOrThrow(Registries.NOISE), seed);
		height = LevelHeightAccessor.create(this.settings.noiseSettings().minY() - room, this.settings.noiseSettings().height() + 2 * room);
		containers = PalettedContainerFactory.create(server.registryAccess());
	}

	/** Our own way can't work this one out. Then the game has to do it, and nobody may notice. */
	private record Failing() implements DensityFunction.SimpleFunction {
		private static volatile boolean failed;

		@Override
		public double compute(FunctionContext place) {
			if (!(place instanceof SinglePointContext)) return 0;
			failed = true;
			throw new IllegalStateException("This is a test. The game has to take over now.");
		}

		@Override
		public double minValue() {
			return 0;
		}

		@Override
		public double maxValue() {
			return 0;
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return KeyDispatchDataCodec.of(MapCodec.unit(this));
		}
	}

	static List<String> problems() {
		return Failing.failed ? List.of() : List.of("Nothing has failed, so this doesn't show if the game would take over");
	}

	/** What packs may do to the land, but the game's own worlds don't. */
	static Map<String, NoiseGeneratorSettings> strangeWorlds(MinecraftServer server) {
		NoiseGeneratorSettings usual = server.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
		var noises = server.registryAccess().lookupOrThrow(Registries.NOISE);
		DensityFunction land = usual.noiseRouter().finalDensity(), veins = usual.noiseRouter().veinToggle(), zero = DensityFunctions.zero();
		DensityFunction hills = DensityFunctions.noise(noises.getOrThrow(Noises.CAVE_CHEESE)), caves = DensityFunctions.noise(noises.getOrThrow(Noises.CAVE_LAYER));
		DensityFunction higher = DensityFunctions.add(DensityFunctions.yClampedGradient(-64, 320, 1, -1), hills);
		// Far out these are not numbers
		DensityFunction islands = DensityFunctions.interpolated(DensityFunctions.endIslands(0));
		// Far below the height where the game looks for grass, everywhere or in some places. Only the pillars of the badlands get up there.
		DensityFunction low = DensityFunctions.yClampedGradient(-64, 96, 1, -1), flat = DensityFunctions.yClampedGradient(-64, 204, 1, -1);
		return Map.of("fails", with(usual, DensityFunctions.add(land, new Failing()), veins),
				"sunken", with(usual, low, veins, false),
				"holes", with(usual, DensityFunctions.rangeChoice(DensityFunctions.noise(noises.getOrThrow(Noises.SURFACE), 6, 0), -9, 0, low, flat), veins, false),
				"veins_everywhere", with(usual, land, DensityFunctions.interpolated(DensityFunctions.yClampedGradient(-16, -8, -1, 1))),
				"islands_on_top", with(usual, DensityFunctions.max(land, DensityFunctions.add(islands, DensityFunctions.yClampedGradient(0, 200, 0.5, -0.5))), veins),
				"islands_choose", with(usual, DensityFunctions.rangeChoice(islands, -1, 1, land, higher), DensityFunctions.add(veins, DensityFunctions.mul(islands, zero))),
				// Without a number in the layer where it starts and ends
				"gap", with(usual, DensityFunctions.max(land, DensityFunctions.yClampedGradient(60, 60, 1, 0.5)), veins),
				// The game takes old numbers for the inner one
				"mixed_twice", with(usual, DensityFunctions.interpolated(DensityFunctions.max(higher, DensityFunctions.interpolated(caves))), veins),
				// The game takes the same number for a whole box
				"remembered", with(usual, DensityFunctions.max(DensityFunctions.interpolated(higher), DensityFunctions.cacheOnce(caves)), veins));
	}

	private static NoiseGeneratorSettings with(NoiseGeneratorSettings usual, DensityFunction land, DensityFunction veins) {
		return with(usual, land, veins, true);
	}

	/** @param water the pillars of the badlands don't stand in water */
	private static NoiseGeneratorSettings with(NoiseGeneratorSettings usual, DensityFunction land, DensityFunction veins, boolean water) {
		NoiseRouter router = usual.noiseRouter();
		NoiseRouter other = new NoiseRouter(router.barrierNoise(), router.fluidLevelFloodednessNoise(), router.fluidLevelSpreadNoise(), router.lavaNoise(), router.temperature(), router.vegetation(),
				router.continents(), router.erosion(), router.depth(), router.ridges(), router.preliminarySurfaceLevel(), land, veins, router.veinRidged(), router.veinGap());
		return new NoiseGeneratorSettings(usual.noiseSettings(), usual.defaultBlock(), usual.defaultFluid(), other, usual.surfaceRule(), usual.spawnTarget(),
				water ? usual.seaLevel() : usual.noiseSettings().minY(), false, water && usual.aquifersEnabled(), usual.oreVeinsEnabled(), false);
	}

	ProtoChunk make(ChunkPos place, List<StructureStart> buildings, GroundTest.Mix mix) {
		StructureManager structures = new StructureManager(null, null, null) {
			@Override
			public List<StructureStart> startsForStructure(ChunkPos chunk, Predicate<Structure> matcher) {
				return buildings.stream().filter(building -> matcher.test(building.getStructure())).toList();
			}
		};
		ProtoChunk chunk = new ProtoChunk(place, UpgradeData.EMPTY, height, containers, null);
		long start = System.nanoTime();
		generator.createBiomes(random, Blender.empty(), structures, chunk).join();
		chunk.setPersistedStatus(ChunkStatus.BIOMES);
		generator.fillFromNoise(Blender.empty(), random, structures, chunk).join();
		BiomeManager near = new BiomeManager((x, y, z) -> mix.at(x * 4, y * 4, z * 4), BiomeManager.obfuscateSeed(seed));
		generator.buildSurface(chunk, new WorldGenerationContext(generator, height), random, structures, near, biomes, Blender.empty());
		nanos = System.nanoTime() - start;
		dig(chunk);
		return chunk;
	}

	/** Digs some holes the way the game digs caves later. In each of them it asks again what is in there, except for the lava at the bottom of the world. */
	private void dig(ProtoChunk chunk) {
		Aquifer water = chunk.getOrCreateNoiseChunk(same -> {
			throw new AssertionError("the formula of the chunk is gone");
		}).aquifer();
		Random random = new Random(chunk.getPos().toLong());
		int bottom = Math.max(settings.noiseSettings().minY(), chunk.getMinY()), lava = bottom + 8;
		for (int n = 0; n < 60; n++) {
			BlockPos column = chunk.getPos().getBlockAt(random.nextInt(16), 0, random.nextInt(16));
			// The first one starts with the lava
			for (int y = n == 0 ? lava : lava + random.nextInt(n % 2 == 0 ? 20 : 120), end = Math.max(bottom, y - 16); y >= end; y--) {
				BlockPos pos = column.atY(y);
				if (chunk.getBlockState(pos).isAir()) continue;
				BlockState state = y <= lava ? Blocks.LAVA.defaultBlockState() : water.computeSubstance(new DensityFunction.SinglePointContext(pos.getX(), y, pos.getZ()), 0);
				if (state == null) continue;
				chunk.setBlockState(pos, state);
				if (water.shouldScheduleFluidUpdate() && !state.getFluidState().isEmpty()) chunk.markPosForPostprocessing(pos);
			}
		}
	}

	/** All biomes of a chunk. */
	List<Object> biomes(ChunkPos place) {
		ProtoChunk chunk = new ProtoChunk(place, UpgradeData.EMPTY, height, containers, null);
		long start = System.nanoTime();
		generator.createBiomes(random, Blender.empty(), new StructureManager(null, null, null) {
			@Override
			public List<StructureStart> startsForStructure(ChunkPos chunk, Predicate<Structure> matcher) {
				return List.of();
			}
		}, chunk).join();
		nanos = System.nanoTime() - start;
		chunk.setPersistedStatus(ChunkStatus.BIOMES);
		List<Object> all = new ArrayList<>();
		for (int y = height.getMinY(); y <= height.getMaxY(); y += 4) for (int n = 0; n < 16; n++) all.add(chunk.getNoiseBiome(place.x * 4 + n / 4, y >> 2, place.z * 4 + n % 4));
		return all;
	}

	private NoiseChunk plan(ChunkPos place) {
		var sea = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
		return NoiseChunk.forChunk(new ProtoChunk(place, UpgradeData.EMPTY, height, containers, null), random, Beardifier.EMPTY, settings, (x, y, z) -> sea, Blender.empty());
	}

	/** How many layers of blocks the game works out, from the bottom up. */
	int workedOut(ChunkPos place) {
		return ((Ground.Layers) plan(place)).pneumono$layers() * settings.noiseSettings().getCellHeight();
	}

	/** The numbers that the game works out for the corners of its boxes. Each list has those above each other. */
	List<double[]> corners(ChunkPos place) {
		NoiseChunk chunk = plan(place);
		List<double[]> columns = new ArrayList<>();
		int boxes = 16 / settings.noiseSettings().getCellWidth();
		chunk.initializeForFirstCellX();
		for (int x = 0; x <= boxes; x++) {
			for (Object corners : numbers(chunk)) for (int z = 0; z <= boxes; z++) columns.add(((Ground.Corners) corners).pneumono$column(true, z).clone());
			if (x == boxes) break;
			chunk.advanceCellX(x);
			chunk.swapSlices();
		}
		return columns;
	}

	private static List<?> numbers(NoiseChunk chunk) {
		try {
			return (List<?>) get(chunk, NoiseChunk.class, "interpolators");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** What the formulas for a chunk are made of, down to the last number. */
	List<Object> formulas(ChunkPos place) {
		try {
			return formulas(plan(place));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private List<Object> formulas(NoiseChunk chunk) throws ReflectiveOperationException {
		List<DensityFunction> all = new ArrayList<>();
		for (String name : List.of("interpolators", "cellCaches")) for (Object part : (List<?>) get(chunk, NoiseChunk.class, name)) all.add((DensityFunction) part);
		all.add((DensityFunction) get(chunk, NoiseChunk.class, "preliminarySurfaceLevel"));
		Object water = get(chunk, NoiseChunk.class, "aquifer");
		if (water instanceof CaveWater) water = get(water, CaveWater.class, "game");
		if (water instanceof Aquifer.NoiseBasedAquifer) for (String name : List.of("barrierNoise", "fluidLevelFloodednessNoise", "fluidLevelSpreadNoise", "lavaNoise", "erosion", "depth")) all.add((DensityFunction) get(water, Aquifer.NoiseBasedAquifer.class, name));
		var climate = NoiseChunk.class.getDeclaredMethod("cachedClimateSampler", NoiseRouter.class, List.class);
		climate.setAccessible(true);
		var sampler = (Climate.Sampler) climate.invoke(chunk, random.router(), settings.spawnTarget());
		all.addAll(List.of(sampler.temperature(), sampler.humidity(), sampler.continentalness(), sampler.erosion(), sampler.depth(), sampler.weirdness()));
		List<Object> parts = new ArrayList<>();
		// What remembers numbers is an object of its own in every chunk. This turns it back into the part of the plan.
		for (DensityFunction part : all) parts.add(part.mapAll(it -> it));
		return parts;
	}

	private static Object get(Object from, Class<?> kind, String name) throws ReflectiveOperationException {
		var field = kind.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(from);
	}
}
