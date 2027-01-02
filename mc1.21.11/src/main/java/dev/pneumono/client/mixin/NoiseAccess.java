package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$Noise")
public interface NoiseAccess {
	@Accessor("noise") DensityFunction.NoiseHolder pneumono$noise();

	@Accessor("xzScale") double pneumono$size();

	/** With zero here, the noise is the same at every height. */
	@Accessor("yScale") double pneumono$height();
}
