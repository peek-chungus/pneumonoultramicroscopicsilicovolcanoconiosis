package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.multiplayer.ClientExplosionTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The smoke where an explosion broke blocks. Its big white clouds are left out in {@code ParticleEngineMixin}. */
@Mixin(ClientExplosionTracker.class)
abstract class ExplosionSmokeMixin {
	@Inject(method = "track", at = @At("HEAD"), cancellable = true)
	private void pneumono$noSmoke(CallbackInfo info) {
		if (Modules.CLEAR_VIEW.hidesExplosions()) info.cancel();
	}
}
