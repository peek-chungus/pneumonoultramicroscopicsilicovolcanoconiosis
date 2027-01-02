package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.PneumonoClient;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** VulkanMod 0.6.8 answers every such question with 0. Mods that ask for the largest picture then make one without any size. */
@Mixin(value = GL11.class, remap = false, priority = 1100) // VulkanMod replaces the method, so come after it
abstract class GL11Mixin {
	@ModifyReturnValue(method = "glGetInteger(I)I", at = @At("RETURN"))
	private static int pneumono$largestPicture(int answer, @Local(argsOnly = true) int question) {
		return question == GL11.GL_MAX_TEXTURE_SIZE && answer == 0 && !PneumonoClient.BASELINE ? VRenderSystem.maxSupportedTextureSize() : answer;
	}
}
