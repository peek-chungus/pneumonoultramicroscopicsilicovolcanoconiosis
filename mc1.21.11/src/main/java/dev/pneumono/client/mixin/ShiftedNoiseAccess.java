package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A noise that is read a bit next to the place. */
@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise")
public interface ShiftedNoiseAccess {
	@Accessor("noise") DensityFunction.NoiseHolder pneumono$noise();

	@Accessor("shiftX") DensityFunction pneumono$shiftX();

	@Accessor("shiftY") DensityFunction pneumono$shiftY();

	@Accessor("shiftZ") DensityFunction pneumono$shiftZ();

	@Accessor("xzScale") double pneumono$size();

	@Accessor("yScale") double pneumono$height();
}
