package dev.pneumono.client.mixin;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Several layers of noise, each with smaller cubes than the one before. */
@Mixin(PerlinNoise.class)
public interface PerlinNoiseAccess {
	@Accessor("noiseLevels") @Nullable ImprovedNoise[] pneumono$layers();

	@Accessor("amplitudes") DoubleList pneumono$heights();

	/** How many cubes of the first layer there are per step. */
	@Accessor("lowestFreqInputFactor") double pneumono$cubes();

	@Accessor("lowestFreqValueFactor") double pneumono$weight();
}
