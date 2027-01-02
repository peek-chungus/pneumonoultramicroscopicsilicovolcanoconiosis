package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ImprovedNoise.class)
public interface ImprovedNoiseAccess {
	/** The numbers from 0 to 255 in random order. */
	@Accessor("p") byte[] pneumono$order();
}
