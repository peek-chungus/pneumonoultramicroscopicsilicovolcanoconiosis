package dev.pneumono.client.platform;

import dev.pneumono.client.early.BiomePicker;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.jspecify.annotations.Nullable;

import java.util.stream.Stream;

/** Works out the climate of a chunk, and picks its biomes. */
public final class ChunkClimate {
	private static final int DEPTH = 4;

	private ChunkClimate() {}

	/** Knows all biomes of the chunk already. Nothing if the game has to find them itself. */
	public static @Nullable NoiseBiomeResolver of(BiomeSource source, Climate.Sampler climate, int left, int bottom, int front, int sizeX, int sizeY, int sizeZ) {
		BiomePicker picker = BiomePicker.of(source);
		if (picker == null) return null;
		DensityVolume places = new DensityVolume(sizeX, sizeY, sizeZ, QuartPos.toBlock(left), QuartPos.toBlock(bottom), QuartPos.toBlock(front), QuartPos.SIZE, QuartPos.SIZE, QuartPos.SIZE);
		DensityBuffer[] numbers = Stream.of(climate.temperature(), climate.humidity(), climate.continentalness(), climate.erosion(), climate.depth(), climate.weirdness()).map(part -> {
			DensityBuffer all = DensityBuffer.createUnpooled(places.size());
			part.sampleVolume(all, places);
			return all;
		}).toArray(DensityBuffer[]::new);
		long[][] columns = new long[sizeX * sizeZ][numbers.length], depths = new long[sizeX * sizeZ][sizeY];
		for (int n = 0; n < columns.length; n++) {
			int start = places.indexUnchecked(n / sizeZ, 0, n % sizeZ);
			for (int i = 0; i < numbers.length; i++) {
				float first = numbers[i].get(start);
				columns[n][i] = Climate.quantizeCoord(first);
				for (int y = 0; y < sizeY; y++) {
					float number = numbers[i].get(start + y);
					if (i == DEPTH) depths[n][y] = Climate.quantizeCoord(number);
					// Only the depth may change with the height.
					else if (number != first) return null;
				}
			}
		}
		Holder<Biome>[] biomes = picker.pick(columns, depths);
		return biomes == null ? null : (x, y, z) -> biomes[((x - left) * sizeZ + z - front) * sizeY + y - bottom];
	}
}
