package dev.pneumono.client.platform;

import dev.pneumono.client.early.BiomePicker;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.stream.Stream;

/** Works out the climate of a chunk once per column of blocks instead of once for each height, and picks its biomes. */
public final class ChunkClimate {
	private ChunkClimate() {}

	/** Knows the biomes of the chunk already, or is the game's own way to find them. */
	public static BiomeResolver of(BiomeResolver game, Climate.Sampler climate, ChunkAccess chunk) {
		BiomePicker picker = game instanceof BiomeSource source ? BiomePicker.of(source) : null;
		if (picker == null || !Stream.of(climate.temperature(), climate.humidity(), climate.continentalness(), climate.erosion(), climate.weirdness()).allMatch(Ground::isSameAtEveryHeight)) return game;
		LevelHeightAccessor heights = chunk.getHeightAccessorForGeneration();
		int left = QuartPos.fromBlock(chunk.getPos().getMinBlockX()), front = QuartPos.fromBlock(chunk.getPos().getMinBlockZ()), bottom = QuartPos.fromBlock(heights.getMinY());
		int width = QuartPos.fromBlock(16), height = QuartPos.fromBlock(heights.getHeight());
		long[][] columns = new long[width * width][], depths = new long[width * width][height];
		for (int n = 0; n < columns.length; n++) {
			int x = QuartPos.toBlock(left + n / width), z = QuartPos.toBlock(front + n % width);
			var ground = new DensityFunction.SinglePointContext(x, heights.getMinY(), z);
			columns[n] = new long[] {number(climate.temperature(), ground), number(climate.humidity(), ground), number(climate.continentalness(), ground), number(climate.erosion(), ground), 0, number(climate.weirdness(), ground)};
			for (int y = 0; y < height; y++) depths[n][y] = number(climate.depth(), new DensityFunction.SinglePointContext(x, QuartPos.toBlock(bottom + y), z));
		}
		Holder<Biome>[] biomes = picker.pick(columns, depths);
		return biomes == null ? game : (x, y, z, sampler) -> biomes[((x - left) * width + z - front) * height + y - bottom];
	}

	private static long number(DensityFunction part, DensityFunction.FunctionContext block) {
		return Climate.quantizeCoord((float) part.compute(block));
	}
}
