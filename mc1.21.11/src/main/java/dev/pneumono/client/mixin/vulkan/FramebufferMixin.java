package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.PneumonoClient;
import net.vulkanmod.gl.VkGlFramebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * When a picture was closed that had been drawn into, VulkanMod 0.6.8 freed the depth it was drawn with too, even while other
 * pictures were still drawn with it. Both are closed on their own anyway, as in OpenGL.
 */
@Mixin(value = VkGlFramebuffer.class, remap = false)
abstract class FramebufferMixin {
	@ModifyArg(method = "deleteFramebuffer", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/gl/VkGlFramebuffer;cleanUp(Z)V"))
	private static boolean pneumono$keepPictures(boolean free) {
		return free && PneumonoClient.BASELINE;
	}
}
