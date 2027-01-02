package dev.pneumono.test.mixin;

import dev.pneumono.test.RandomBlocksTest;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While {@link RandomBlocksTest} counts particles, none are made. */
@Mixin(ParticleEngine.class)
abstract class ParticleProbe {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void pneumono$count(ParticleOptions particle, double x, double y, double z, double toX, double toY, double toZ, CallbackInfoReturnable<Particle> info) {
		if (RandomBlocksTest.count(particle.getType())) info.setReturnValue(null);
	}
}
