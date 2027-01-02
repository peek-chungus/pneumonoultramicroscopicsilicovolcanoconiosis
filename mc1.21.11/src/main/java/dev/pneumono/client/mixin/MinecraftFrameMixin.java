package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.FrameLimiter;
import dev.pneumono.client.platform.FrameQueue;
import dev.pneumono.client.platform.NewestMouse;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftFrameMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void pneumono$waitForGraphicsCard(boolean advanceGameTime, CallbackInfo info) {
		FrameQueue.beforeFrame();
	}

	/** Waiting for the graphics card and running a tick both happen after the game read the mouse. Often there was nothing to wait for. */
	@Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V"))
	private void pneumono$newestMouse(boolean advanceGameTime, CallbackInfo info) {
		if (advanceGameTime && Modules.LOW_LATENCY.shouldReadMouse() && !NewestMouse.isFresh(250_000)) NewestMouse.read();
	}

	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V"))
	private void pneumono$evenFrames(int fps, Operation<Void> limit) {
		if (Modules.SMOOTH_MOTION.on()) FrameLimiter.limit(fps);
		else limit.call(fps);
	}

	@Inject(method = "runTick", at = @At("RETURN"))
	private void pneumono$frameSent(boolean advanceGameTime, CallbackInfo info) {
		FrameQueue.afterFrame();
	}
}
