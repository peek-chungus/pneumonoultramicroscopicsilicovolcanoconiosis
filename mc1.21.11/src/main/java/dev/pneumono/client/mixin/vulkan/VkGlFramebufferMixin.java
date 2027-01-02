package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import dev.pneumono.client.vulkan.VulkanPipelines;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = VkGlFramebuffer.class, remap = false)
abstract class VkGlFramebufferMixin {
	/**
	 * Told to draw on the screen again, VulkanMod lets the graphics card finish what it draws on and then start over with the same
	 * picture. ImmediatelyFast tells it so at the end of every frame, when it draws on the screen already. Then it can just go on.
	 */
	@WrapOperation(method = "bindFramebuffer", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/vulkan/Renderer;endRenderPass()V"))
	private static void pneumono$goOn(Renderer renderer, Operation<Void> end) {
		Framebuffer screen = renderer.getMainPass().getMainFramebuffer();
		if (screen == null || renderer.getBoundFramebuffer() != screen || VulkanPipelines.BERYL || !Modules.FAST_DRAWING.on()) {
			end.call(renderer);
			return;
		}
		Renderer.setViewportState(0, 0, screen.getWidth(), screen.getHeight());
		Renderer.setScissor(0, 0, screen.getWidth(), screen.getHeight());
	}
}
