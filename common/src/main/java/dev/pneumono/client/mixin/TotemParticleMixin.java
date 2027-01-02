package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.TotemParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The green and yellow sparks around a player whom a totem saved. They fly as always, only smaller. */
@Mixin(TotemParticle.class)
abstract class TotemParticleMixin extends SingleQuadParticle {
	private TotemParticleMixin(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
		super(level, x, y, z, sprite);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void pneumono$smaller(CallbackInfo info) {
		quadSize *= Modules.CLEAR_VIEW.size(Modules.CLEAR_VIEW.totemParticles);
	}
}
