package dev.pneumono.client.platform;

import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.OreVeinifier;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

import java.util.List;

/** The game's code for the bare ground and the biomes. */
public final class LandClasses {
	public static final List<Class<?>> ALL = List.of(
			NoiseBasedChunkGenerator.class, NoiseChunk.class, NoiseRouter.class, RandomState.class, DensityFunctions.class, CubicSpline.class, BlendedNoise.class,
			NormalNoise.class, PerlinNoise.class, ImprovedNoise.class, Aquifer.class, OreVeinifier.class, Beardifier.class, SurfaceSystem.class, SurfaceRules.class,
			Climate.class, MultiNoiseBiomeSource.class, BiomeManager.class);

	private LandClasses() {}
}
