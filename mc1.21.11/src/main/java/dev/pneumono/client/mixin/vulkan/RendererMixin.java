package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.vulkan.BufferMemory;
import dev.pneumono.client.vulkan.ModPictures;
import dev.pneumono.client.vulkan.VulkanPipelines;
import net.vulkanmod.vulkan.Renderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Renderer.class, remap = false)
abstract class RendererMixin {
	@Inject(method = "beginFrame", at = @At("RETURN"))
	private void pneumono$newFrame(CallbackInfo info) {
		BufferMemory.newFrame();
		VulkanPipelines.newFrame();
	}

	/** VulkanMod turns the area around for its own kind of picture, so for the other kind this gives it one that comes out right. */
	@ModifyVariable(method = "setScissor", at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private static int pneumono$cutFromBottom(int y, @Local(argsOnly = true, ordinal = 3) int height) {
		return ModPictures.drawnFromBottom() ? Renderer.getInstance().getBoundFramebuffer().getHeight() - height - y : y;
	}

	@Inject(method = "cleanUpResources", at = @At("HEAD"))
	private void pneumono$stop(CallbackInfo info) {
		VulkanPipelines.stop();
	}
}
