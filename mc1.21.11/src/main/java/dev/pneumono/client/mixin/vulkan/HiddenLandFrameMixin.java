package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.vulkan.HiddenParts;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.culling.Frustum;
import net.vulkanmod.render.chunk.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldRenderer.class, remap = false)
abstract class HiddenLandFrameMixin {
	@Shadow private boolean graphNeedsUpdate;

	/** A new search is also worth it when less land has to be drawn after it. */
	@Inject(method = "setupRenderer", at = @At("HEAD"))
	private void pneumono$hide(Camera camera, Frustum view, boolean captured, boolean spectator, CallbackInfo info) {
		if (HiddenParts.frame(camera, view, spectator)) graphNeedsUpdate = true;
	}
}
