package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.Benchmark;
import dev.pneumono.client.camera.OwnCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow protected abstract void setRotation(float yaw, float pitch);
	@Shadow protected abstract void setPosition(Vec3 place);

	@ModifyExpressionValue(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	private float pneumono$yaw(float yaw) {
		return OwnCamera.yaw(Benchmark.yaw(yaw));
	}

	@ModifyExpressionValue(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	private float pneumono$pitch(float pitch) {
		return OwnCamera.pitch(Benchmark.pitch(pitch));
	}

	/** The game has put the camera behind the player. With Freecam it is somewhere else. */
	@Inject(method = "setup", at = @At("TAIL"))
	private void pneumono$flyAway(Level level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo info) {
		if (!OwnCamera.flying()) return;
		setRotation(OwnCamera.yaw(0), OwnCamera.pitch(0));
		setPosition(OwnCamera.place(partialTick));
	}
}
