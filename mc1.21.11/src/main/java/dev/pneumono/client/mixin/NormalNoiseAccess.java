package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NormalNoise.class)
public interface NormalNoiseAccess {
	@Accessor("first") PerlinNoise pneumono$first();

	@Accessor("second") PerlinNoise pneumono$second();

	@Accessor("valueFactor") double pneumono$height();
}
