package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Long caves. Another number says how much the noise is stretched. */
@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$WeirdScaledSampler")
public interface StretchedNoiseAccess {
	@Accessor("noise") DensityFunction.NoiseHolder pneumono$noise();

	@Accessor("input") DensityFunction pneumono$number();
}
