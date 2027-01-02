package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.Modules;
import dev.pneumono.client.visual.Fog;
import dev.pneumono.client.visual.NoFog;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game uses this class only for fog in open air. */
@Mixin(AtmosphericFogEnvironment.class)
abstract class AtmosphericFogMixin {
	@Unique
	private final Vector3f pneumono$color = new Vector3f();

	/** It pulls the sky and the clouds in as well, so it is better never made than taken away. */
	@ModifyExpressionValue(method = "setupFog", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/BossHealthOverlay;shouldCreateWorldFog()Z"))
	private boolean pneumono$bossFog(boolean boss, @Local(argsOnly = true) float renderDistance) {
		return boss && !Modules.NO_FOG.removes(NoFog.BOSS, renderDistance);
	}

	@Inject(method = "setupFog", at = @At("TAIL"))
	private void pneumono$distance(FogData fog, Camera camera, ClientLevel level, float renderDistance, DeltaTracker deltaTracker, CallbackInfo info) {
		Modules.NO_FOG.apply(fog, renderDistance);
		if (Modules.FOG.on()) Modules.FOG.apply(fog, renderDistance);
	}

	/** Dims with the game's own fog, so a custom color does not glow at night. Places without a night keep the full color. */
	@ModifyReturnValue(method = "getBaseColor", at = @At("RETURN"))
	private Vector3fc pneumono$color(Vector3fc normal, ClientLevel level) {
		Fog fog = Modules.FOG;
		if (!fog.on() || !fog.color.get()) return normal;
		float brightness = level.dimensionType().hasFixedTime() ? 1 : Math.max(normal.x(), Math.max(normal.y(), normal.z()));
		return pneumono$color.set(fog.channel(fog.red, brightness), fog.channel(fog.green, brightness), fog.channel(fog.blue, brightness));
	}
}
