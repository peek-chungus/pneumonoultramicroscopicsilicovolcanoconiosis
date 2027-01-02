package dev.pneumono.test;

import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.NoiseBiomeChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRules;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** Makes the ground of single chunks, with no world around them. */
final class GroundMaker {
	private final NoiseBasedChunkGenerator generator;
	private final NoiseGeneratorSettings settings;
	private final RandomState random;
	private final LevelHeightAccessor height;
	private final PalettedContainerFactory containers;
	/** How long the last one took. */
	long nanos;

	/** @param room between the land and the top and the bottom of the world */
	GroundMaker(MinecraftServer server, Holder<NoiseGeneratorSettings> settings, long seed, int room) {
		this(server, settings, new FixedBiomeSource(server.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS)), seed, room);
	}

	GroundMaker(MinecraftServer server, Holder<NoiseGeneratorSettings> settings, BiomeSource source, long seed, int room) {
		this.settings = settings.value();
		generator = new NoiseBasedChunkGenerator(source, settings);
		height = LevelHeightAccessor.create(this.settings.noiseSettings().minY() - room, this.settings.noiseSettings().height() + 2 * room);
		random = RandomState.createForGenerator(server.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator, height);
		containers = PalettedContainerFactory.create(server.registryAccess().lookupOrThrow(Registries.BIOME));
	}

	static List<String> problems() {
		return List.of();
	}

	/** What packs may do to the land, but the game's own worlds don't. */
	static Map<String, NoiseGeneratorSettings> strangeWorlds(MinecraftServer server) {
		NoiseGeneratorSettings usual = server.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
		var noises = server.registryAccess().lookupOrThrow(Registries.NOISE);
		DensityFunction land = usual.noiseRouter().finalDensity();
		DensityFunction hills = DensityFunctions.noise(noises.getOrThrow(Noises.CAVE_CHEESE)), caves = DensityFunctions.noise(noises.getOrThrow(Noises.CAVE_LAYER));
		DensityFunction higher = DensityFunctions.add(DensityFunctions.yClampedGradient(-64, 320, 1, -1), hills);
		// Below zero, a root is not a number
		DensityFunction root = DensityFunctions.linearUpscale(DensityFunctions.sqrt(hills), 4, 8);
		OreVeinRule veins = OreVeinRule.VeinType.COPPER.create(DensityFunctions.add(root, DensityFunctions.constant(-0.2F)), DensityFunctions.constant(0.2F), caves);
		MaterialRule rules = usual.materialRule().value();
		// Far below the height where the game looks for grass, everywhere or in some places. Only the pillars of the badlands get up there.
		DensityFunction low = DensityFunctions.yClampedGradient(-64, 96, 1, -1), flat = DensityFunctions.yClampedGradient(-64, 204, 1, -1);
		return Map.of("sunken", with(usual, low, rules, false),
				"holes", with(usual, DensityFunctions.rangeChoice(DensityFunctions.noise(noises.getOrThrow(Noises.SURFACE), 6, 0), -9, 0, low, flat), rules, false),
				"roots_on_top", with(usual, DensityFunctions.max(root, land), rules),
				"roots_below", with(usual, DensityFunctions.min(land, root), rules),
				"roots_choose", with(usual, DensityFunctions.rangeChoice(root, 0, 5, land, higher), MaterialRules.sequence(veins, rules)));
	}

	private static NoiseGeneratorSettings with(NoiseGeneratorSettings usual, DensityFunction land, MaterialRule rules) {
		return with(usual, land, rules, true);
	}

	/** @param water the pillars of the badlands don't stand in water */
	private static NoiseGeneratorSettings with(NoiseGeneratorSettings usual, DensityFunction land, MaterialRule rules, boolean water) {
		NoiseRouter router = usual.noiseRouter();
		NoiseRouter other = new NoiseRouter(router.temperature(), router.vegetation(), router.continents(), router.erosion(), router.depth(), router.ridges(), router.chunkSurfaceLevel(), land);
		return new NoiseGeneratorSettings(usual.noiseSettings(), usual.defaultFluid(), other, Holder.direct(rules), usual.spawnTarget(),
				water ? usual.seaLevel() : usual.noiseSettings().minY(), false, water ? usual.aquifers() : Optional.empty(), false, usual.debugFunctions());
	}

	ProtoChunk make(ChunkPos place, List<StructureStart> buildings, GroundTest.Mix biomes) {
		StructureManager structures = new StructureManager(null, null, null) {
			@Override
			public List<StructureStart> startsForStructure(int x, int z, Predicate<Structure> matcher) {
				return buildings.stream().filter(building -> matcher.test(building.getStructure())).toList();
			}
		};
		ProtoChunk chunk = new ProtoChunk(place, UpgradeData.EMPTY, height, containers, null);
		generator.createNoiseBiomes(random, Blender.empty(), chunk, containers).join();
		LevelChunkSection[] sections = chunk.getSections();
		for (int n = 0; n < sections.length; n++) sections[n].fillBiome(biomes::at, place.getMinBlockX(), SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(n)), place.getMinBlockZ());
		chunk.setPersistedStatus(ChunkStatus.BIOMES);
		long start = System.nanoTime();
		generator.buildTerrain(chunk, Blender.empty(), random, structures, null, chunk.collectBiomesInPalette(new HashSet<>())).join();
		nanos = System.nanoTime() - start;
		return chunk;
	}

	/** All biomes of a chunk, first for every 4x4x4 blocks and then for every block. */
	List<Object> biomes(ChunkPos place) {
		ProtoChunk chunk = new ProtoChunk(place, UpgradeData.EMPTY, height, containers, null);
		long start = System.nanoTime();
		generator.createNoiseBiomes(random, Blender.empty(), chunk, containers).join();
		NoiseBiomeChunk picked = chunk.getNoiseBiomeChunk();
		// Next to the chunk, it goes on like at the other end.
		generator.createBiomes(picked, random, chunk).join();
		nanos = System.nanoTime() - start;
		List<Object> all = new ArrayList<>();
		for (int y = height.getMinY(); y <= height.getMaxY(); y += 4) for (int n = 0; n < 16; n++) all.add(picked.getNoiseBiome(place.x() * 4 + n / 4, y >> 2, place.z() * 4 + n % 4));
		for (int y = height.getMinY(); y <= height.getMaxY(); y++) for (int n = 0; n < 256; n++) all.add(chunk.getSection(chunk.getSectionIndex(y)).getBiomes().get(n / 16, y & 15, n % 16));
		return all;
	}

	/** This version works its formulas out in another way, which stays as it is. */
	List<Object> formulas(ChunkPos place) {
		return List.of();
	}

	List<double[]> corners(ChunkPos place) {
		return List.of();
	}

	/** How many layers of blocks the game works out, from the bottom up. */
	int workedOut(ChunkPos place) {
		var sea = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
		var land = settings.noiseSettings().clampToHeightAccessor(height);
		var all = new DensityVolume(16, land.height(), 16, place.getMinBlockX(), land.minY(), place.getMinBlockZ());
		try (NoiseChunk chunk = new NoiseChunk(random, all, ContextMap.EMPTY, settings.noiseRouter().finalDensity(), settings.aquifers().orElse(null), (x, y, z) -> sea)) {
			return chunk.volume().sizeY();
		}
	}
}
