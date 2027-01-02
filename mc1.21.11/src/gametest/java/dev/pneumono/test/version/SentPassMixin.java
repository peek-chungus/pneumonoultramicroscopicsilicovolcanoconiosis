package dev.pneumono.test.version;

import dev.pneumono.test.Sent;
import org.lwjgl.vulkan.KHRDynamicRendering;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRenderingInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = KHRDynamicRendering.class, remap = false)
abstract class SentPassMixin {
	@Inject(method = "vkCmdBeginRenderingKHR", at = @At("HEAD"))
	private static void pneumono$pass(VkCommandBuffer commands, VkRenderingInfo pass, CallbackInfo info) {
		Sent.now.passes++;
	}
}
