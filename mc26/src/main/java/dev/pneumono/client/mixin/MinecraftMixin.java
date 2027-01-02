package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Frames;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WorldLoadTimer;
import dev.pneumono.client.ZoomState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Shadow @Final public GameRenderer gameRenderer;

	@Inject(method = "renderFrame", at = @At("HEAD"))
	private void pneumono$frame(boolean advanceGameTime, CallbackInfo info) {
		Frames.onFrame();
	}

	@Inject(method = "doWorldLoad", at = @At("HEAD"))
	private void pneumono$worldLoad(CallbackInfo info) {
		WorldLoadTimer.serverStarting();
	}

	/** New worlds keep the loading screen up for an extra 500 ms after they are ready. */
	@ModifyExpressionValue(method = "doWorldLoad", at = @At(value = "CONSTANT", args = "longValue=500"))
	private long pneumono$noCloseDelay(long delay) {
		return Modules.FAST_WORLD_LOAD.on() ? 0 : delay;
	}

	/** A benchmark runs without VSync, whatever the player has set. */
	@ModifyExpressionValue(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;", ordinal = 0), slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;enableVsync()Lnet/minecraft/client/OptionInstance;")))
	private Object pneumono$noVsync(Object vsync) {
		return Benchmark.running() ? Boolean.FALSE : vsync;
	}

	/** The first two keys read are the ones that save and load a creative hotbar. Saving is on C too, the same key as zoom. */
	@WrapOperation(method = "handleKeybinds", at = {
			@At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 0),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 1)})
	private boolean pneumono$keepSavedHotbars(KeyMapping key, Operation<Boolean> isDown) {
		return isDown.call(key) && !ZoomState.uses(key);
	}

	/** Attacking, using, the inventory and all the other keys. */
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;overlay()Lnet/minecraft/client/gui/screens/Overlay;"))
	private Overlay pneumono$keysWhileLoading(Overlay overlay) {
		return Modules.KEEP_PLAYING.blocking(overlay);
	}

	@Inject(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V"))
	private void pneumono$slotPicked(CallbackInfo info) {
		ZoomState.slotPicked((Minecraft) (Object) this);
	}

	/**
	 * The game makes the camera forget the world first, but then draws one more frame while leaving, and the camera takes hold of
	 * it again. The whole old world stayed in memory until the next one had opened.
	 */
	@Inject(method = {"disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", "clearClientLevel"}, at = @At("TAIL"))
	private void pneumono$letWorldGo(CallbackInfo info) {
		if (!PneumonoClient.BASELINE) gameRenderer.mainCamera().reset();
	}
}
