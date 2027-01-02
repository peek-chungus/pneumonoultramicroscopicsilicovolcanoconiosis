package dev.pneumono.test;

import dev.pneumono.client.platform.Ground;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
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

import java.util.List;
import java.util.Map;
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
		this.settings = settings.value();
		this.seed = seed;
		biomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
		generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(biomes.getOrThrow(Biomes.PLAINS)), settings);
		random = RandomState.create(this.settings, server.registryAccess().lookupOrThrow(Registries.NOISE), seed);
		height = LevelHeightAccessor.create(this.settings.noiseSettings().minY() - room, this.settings.noiseSettings().height() + 2 * room);
		containers = PalettedContainerFactory.create(server.registryAccess());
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
		return Map.of("sunken", with(usual, low, veins, false),
				"holes", with(usual, DensityFunctions.rangeChoice(DensityFunctions.noise(noises.getOrThrow(Noises.SURFACE), 6, 0), -9, 0, low, flat), veins, false),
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
		return chunk;
	}

	/** How many layers of blocks the game works out, from the bottom up. */
	int workedOut(ChunkPos place) {
		var sea = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
		var chunk = NoiseChunk.forChunk(new ProtoChunk(place, UpgradeData.EMPTY, height, containers, null), random, Beardifier.EMPTY, settings, (x, y, z) -> sea, Blender.empty());
		return ((Ground.Layers) chunk).pneumono$layers() * settings.noiseSettings().getCellHeight();
	}
}
