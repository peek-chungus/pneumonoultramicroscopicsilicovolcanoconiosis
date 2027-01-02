package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.VulkanPipelines;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import net.vulkanmod.interfaces.shader.ExtendedRenderPipeline;
import net.vulkanmod.render.engine.VkGpuDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = VkGpuDevice.class, remap = false)
abstract class GpuDeviceMixin {
	@Shadow
	protected abstract String getCachedShaderSrc(Identifier shader, ShaderType type, ShaderDefines defines, ShaderSource sources);

	/**
	 * Each time the game loads its resources, it makes all its pipelines again. Big servers send a resource pack with every move
	 * from one of their worlds to another, so that happened right before each new world, and what the first picture needs was
	 * missing again. Most packs change no shaders, or only a few. All others would come out the same, so they stay.
	 */
	@WrapOperation(method = "precompilePipeline", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/engine/VkGpuDevice;compilePipeline"))
	private void pneumono$keepSame(VkGpuDevice device, RenderPipeline type, ShaderSource sources, Operation<Void> compile) {
		if (!VulkanPipelines.keepsSame()) {
			compile.call(device, type, sources);
			return;
		}
		String vertex = getCachedShaderSrc(type.getVertexShader(), ShaderType.VERTEX, type.getShaderDefines(), sources);
		String fragment = getCachedShaderSrc(type.getFragmentShader(), ShaderType.FRAGMENT, type.getShaderDefines(), sources);
		ExtendedRenderPipeline mod = ExtendedRenderPipeline.of(type);
		if (mod.getPipeline() instanceof VulkanPipelines.Access last && last.pneumono$isMadeFrom(vertex, fragment)) return;
		compile.call(device, type, sources);
		if (mod.getPipeline() instanceof VulkanPipelines.Access made) made.pneumono$setMadeFrom(vertex, fragment);
	}

	/** OpenGL lets a mod ask for more smaller versions of a picture than there can be, like Xaero's World Map does. With Vulkan that may crash the driver. */
	@ModifyArg(method = "createTexture*", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/vulkan/texture/VulkanImage$Builder;setMipLevels(I)Lnet/vulkanmod/vulkan/texture/VulkanImage$Builder;"))
	private int pneumono$onlyPossible(int levels, @Local(argsOnly = true, ordinal = 1) int width, @Local(argsOnly = true, ordinal = 2) int height) {
		return PneumonoClient.BASELINE ? levels : Math.min(levels, 32 - Integer.numberOfLeadingZeros(Math.max(width, height)));
	}
}
