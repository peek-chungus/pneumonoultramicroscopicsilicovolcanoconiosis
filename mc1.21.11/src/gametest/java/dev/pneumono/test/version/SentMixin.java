package dev.pneumono.test.version;

import dev.pneumono.test.Sent;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts what all mods tell the graphics card to draw. */
@Mixin(value = VK10.class, remap = false)
abstract class SentMixin {
	@Inject(method = "vkCmdDraw", at = @At("HEAD"))
	private static void pneumono$draw(VkCommandBuffer commands, int corners, int times, int first, int firstTime, CallbackInfo info) {
		Sent.now.draws++;
		Sent.now.corners += corners * times;
	}

	@Inject(method = "vkCmdDrawIndexed", at = @At("HEAD"))
	private static void pneumono$drawIndexed(VkCommandBuffer commands, int corners, int times, int first, int offset, int firstTime, CallbackInfo info) {
		Sent.now.draws++;
		Sent.now.corners += corners * times;
	}

	@Inject(method = "vkCmdDrawIndexedIndirect", at = @At("HEAD"))
	private static void pneumono$drawLand(VkCommandBuffer commands, long buffer, long offset, int parts, int stride, CallbackInfo info) {
		Sent.now.draws++;
	}

	@Inject(method = "vkCmdBindIndexBuffer", at = @At("HEAD"))
	private static void pneumono$list(VkCommandBuffer commands, long buffer, long offset, int type, CallbackInfo info) {
		if (type == VK10.VK_INDEX_TYPE_UINT32) Sent.now.bigLists++;
	}
}
