package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The noise that gives the land its shape. */
@Mixin(BlendedNoise.class)
public interface BlendedNoiseAccess {
	@Accessor("minLimitNoise") PerlinNoise pneumono$low();

	@Accessor("maxLimitNoise") PerlinNoise pneumono$high();

	/** Says how much of the other two. */
	@Accessor("mainNoise") PerlinNoise pneumono$choice();

	@Accessor("xzMultiplier") double pneumono$size();

	@Accessor("yMultiplier") double pneumono$height();

	@Accessor("xzFactor") double pneumono$choiceSize();

	@Accessor("yFactor") double pneumono$choiceHeight();

	@Accessor("smearScaleMultiplier") double pneumono$cliffs();
}
