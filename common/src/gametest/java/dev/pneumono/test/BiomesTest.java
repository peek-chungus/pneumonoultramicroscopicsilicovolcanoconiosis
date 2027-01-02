package dev.pneumono.test;

import dev.pneumono.client.Modules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

/** Our client picks all biomes of a chunk at once. They have to be the same as those that the game picks one by one. */
public final class BiomesTest implements FabricClientGameTest {
	private static final int CHUNKS = 300;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		List<String> problems = new ArrayList<>();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runOnServer(server -> {
				compare(server, NoiseGeneratorSettings.OVERWORLD, source(server, MultiNoiseBiomeSourceParameterLists.OVERWORLD), 30, problems);
				compare(server, NoiseGeneratorSettings.LARGE_BIOMES, source(server, MultiNoiseBiomeSourceParameterLists.OVERWORLD), 10, problems);
				compare(server, NoiseGeneratorSettings.NETHER, source(server, MultiNoiseBiomeSourceParameterLists.NETHER), 5, problems);
				// The game always picks these, but it asks for the climate that we worked out
				compare(server, NoiseGeneratorSettings.END, TheEndBiomeSource.create(server.registryAccess().lookupOrThrow(Registries.BIOME)), 4, problems);
			});
		} finally {
			Modules.FAST_WORLD_LOAD.enabled.reset();
		}
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	private static BiomeSource source(MinecraftServer server, ResourceKey<MultiNoiseBiomeSourceParameterList> list) {
		return MultiNoiseBiomeSource.createFromPreset(server.registryAccess().lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(list));
	}

	private static void compare(MinecraftServer server, ResourceKey<NoiseGeneratorSettings> settings, BiomeSource biomes, int atLeast, List<String> problems) {
		GroundMaker maker = new GroundMaker(server, server.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settings), biomes, 5, 0);
		Random random = new Random(3);
		Set<Object> seen = new HashSet<>();
		long[] nanos = new long[2];
		int different = 0;
		for (int n = 0; n < CHUNKS; n++) {
			ChunkPos place = new ChunkPos(random.nextInt(-10_000, 10_000), random.nextInt(-10_000, 10_000));
			List<List<Object>> picked = new ArrayList<>(List.of(List.of(), List.of()));
			for (int turn = 0; turn < 2; turn++) {
				int fast = (turn + n) % 2;
				Modules.FAST_WORLD_LOAD.enabled.set(fast == 1);
				picked.set(fast, maker.biomes(place));
				if (n >= CHUNKS / 2) nanos[fast] += maker.nanos;
			}
			seen.addAll(picked.getFirst());
			if (picked.getFirst().equals(picked.getLast())) continue;
			different++;
			List<Integer> places = IntStream.range(0, picked.getFirst().size()).filter(i -> picked.getFirst().get(i) != picked.getLast().get(i)).boxed().toList();
			problems.add(places.size() + " other biomes in chunk " + place + " of " + settings.identifier().getPath() + ", the first one is number " + places.getFirst() + " of " + picked.getFirst().size() + ": " + picked.getLast().get(places.getFirst()) + " instead of " + picked.getFirst().get(places.getFirst()));
		}
		String name = settings.identifier().getPath();
		System.out.printf("Biomes of %s: %d of %d chunks are different, with %d biomes. The game takes %.2f ms, ours %.2f ms%n", name, different, CHUNKS, seen.size(), nanos[0] * 2 / 1e6 / CHUNKS, nanos[1] * 2 / 1e6 / CHUNKS);
		if (seen.size() < atLeast) problems.add("Only " + seen.size() + " biomes in the test for " + name);
	}
}
