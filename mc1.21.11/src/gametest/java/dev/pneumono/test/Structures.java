package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.world.StructureBiomes;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;

/** Checks that asking for the biome first finds structures in exactly the same places as the game. */
final class Structures {
	private static final int PLACES = 60;
	private static final long SEED = 8675309;

	private Structures() {}

	/** The world itself can be flat. What is checked here is a normal one that nobody has to make for it. */
	static void check(ServerLevel level) {
		RegistryAccess registries = level.registryAccess();
		int found = 0, places = 0;
		long[] time = new long[2];
		int ruledOut = StructureBiomes.ruledOut;
		for (ResourceKey<LevelStem> dimension : List.of(LevelStem.OVERWORLD, LevelStem.END)) {
			NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions().get(dimension).orElseThrow().generator();
			RandomState state = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), SEED);
			Random random = new Random(4);
			Map<String, Integer> all = new TreeMap<>();
			for (Holder.Reference<Structure> structure : registries.lookupOrThrow(Registries.STRUCTURE).listElements().toList()) {
				if (structure.value().biomes().stream().noneMatch(generator.getBiomeSource().possibleBiomes()::contains)) continue;
				for (int i = 0; i < PLACES; i++) {
					ChunkPos chunk = new ChunkPos(random.nextInt(4000) - 2000, random.nextInt(4000) - 2000);
					String[] answers = new String[2];
					for (int on = 0; on < 2; on++) {
						Modules.FAST_WORLDS.enabled.set(on == 1);
						long start = System.nanoTime();
						Optional<Structure.GenerationStub> point = structure.value().findValidGenerationPoint(new Structure.GenerationContext(registries, generator, generator.getBiomeSource(), state,
								level.getStructureManager(), SEED, chunk, level.getServer().getLevel(dimension == LevelStem.END ? Level.END : Level.OVERWORLD), structure.value().biomes()::contains));
						time[on] += System.nanoTime() - start;
						answers[on] = point.map(p -> p.position().toShortString()).orElse("nothing");
					}
					if (!answers[0].equals(answers[1])) throw new AssertionError(structure.key().identifier() + " in chunk " + chunk + ": " + answers[1] + ", not " + answers[0]);
					places++;
					if (answers[0].equals("nothing")) continue;
					found++;
					all.merge(structure.key().identifier().getPath(), 1, Integer::sum);
				}
			}
			PneumonoClient.LOGGER.info("Structures: {}", all);
		}
		ruledOut = StructureBiomes.ruledOut - ruledOut;
		PneumonoClient.LOGGER.info("Structures: {} found in {} places, {} ruled out by their biome, {} ms instead of {}", found, places, ruledOut, time[1] / 1_000_000, time[0] / 1_000_000);
		if (found < 100 || ruledOut < places / 4) throw new AssertionError(found + " structures found, " + ruledOut + " ruled out by their biome");
	}
}
