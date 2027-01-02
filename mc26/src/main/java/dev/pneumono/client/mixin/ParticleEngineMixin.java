package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.particle.HugeExplosionParticle;
import net.minecraft.client.particle.HugeExplosionSeedParticle;
import net.minecraft.client.particle.ItemPickupParticle;
import net.minecraft.client.particle.NoRenderParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.ThreadLocalRandom;

@Mixin(ParticleEngine.class)
abstract class ParticleEngineMixin {
	/**
	 * Every particle passes here. The game still gets the particle it made, because fireworks change theirs afterwards.
	 * Items flying to the player stay, and so do the invisible particles that start others and play the firework sounds.
	 */
	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void pneumono$reduce(Particle particle, CallbackInfo info) {
		if (Modules.CLEAR_VIEW.hidesExplosions() && (particle instanceof HugeExplosionParticle || particle instanceof HugeExplosionSeedParticle)) {
			info.cancel();
			return;
		}
		if (particle instanceof NoRenderParticle || particle instanceof ItemPickupParticle) return;
		if (Modules.CLEAR_VIEW.hidesParticles()) {
			info.cancel();
			return;
		}
		if (!Modules.PARTICLES.on()) return;
		if (ThreadLocalRandom.current().nextInt(100) >= Modules.PARTICLES.amount.asInt()) info.cancel();
	}
}
