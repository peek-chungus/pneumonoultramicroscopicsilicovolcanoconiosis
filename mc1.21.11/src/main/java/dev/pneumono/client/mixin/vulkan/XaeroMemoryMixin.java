package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.PneumonoClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Xaero's World Map asks OpenGL how much memory the graphics card has left, and the game crashed. Without an answer it goes by its own setting. */
@Pseudo
@Mixin(targets = "xaero.map.MapLimiter", remap = false)
abstract class XaeroMemoryMixin {
	@Inject(method = "updateAvailableVRAM", at = @At("HEAD"), cancellable = true, require = 0)
	private void pneumono$unknown(CallbackInfo info) {
		if (!PneumonoClient.BASELINE) info.cancel();
	}
}
