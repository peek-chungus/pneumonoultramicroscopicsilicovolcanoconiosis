package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.BufferMemory;
import dev.pneumono.client.vulkan.ModPictures;
import net.vulkanmod.render.engine.VkCommandEncoder;
import net.vulkanmod.render.engine.VkGpuTexture;
import net.vulkanmod.vulkan.Renderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;

/** Lets mods draw into {@link ModPictures pictures of their own}, and keeps {@link BufferMemory what was drawn before} as it was. */
@Mixin(value = VkCommandEncoder.class, remap = false)
abstract class CommandEncoderMixin {
	@ModifyExpressionValue(method = {"createRenderPass*", "clearColorTexture", "clearColorAndDepthTextures*"},
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;getColorTexture()Lcom/mojang/blaze3d/textures/GpuTexture;", remap = true))
	private GpuTexture pneumono$screen(GpuTexture inPlace) {
		return ModPictures.screen(inPlace);
	}

	@WrapOperation(method = "createRenderPass*", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/opengl/GlStateManager;_viewport(IIII)V", remap = true))
	private void pneumono$drawFromBottom(int x, int y, int width, int height, Operation<Void> viewport, @Local(argsOnly = true, ordinal = 0) GpuTextureView picture) {
		if (ModPictures.fromBottom(picture.texture())) viewport.call(x, y + height, width, -height);
		else viewport.call(x, y, width, height);
	}

	/** VulkanMod has turned the area around for a picture of its own kind, so this turns it back. */
	@ModifyVariable(method = "clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;ILcom/mojang/blaze3d/textures/GpuTexture;DIIII)V", argsOnly = true, ordinal = 2,
			at = @At(value = "INVOKE", target = "Lnet/vulkanmod/vulkan/Renderer;getBoundFramebuffer()Lnet/vulkanmod/vulkan/framebuffer/Framebuffer;"))
	private int pneumono$clearFromBottom(int y, @Local(argsOnly = true, ordinal = 0) GpuTexture picture, @Local(argsOnly = true, ordinal = 4) int height) {
		return ModPictures.fromBottom(picture) ? picture.getHeight(0) - height - y : y;
	}

	/** VulkanMod only cleared it before the next thing was drawn into it. If nothing was, the last content was still there. */
	@Inject(method = "clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;ILcom/mojang/blaze3d/textures/GpuTexture;D)V", at = @At("RETURN"))
	private void pneumono$clearNow(GpuTexture picture, int color, GpuTexture depth, double clearDepth, CallbackInfo info) {
		if (ModPictures.fromBottom(picture) && Renderer.isRecording()) ((VkGpuTexture) picture).getFbo(depth).bind();
	}

	/** The depth of the screen was never cleared while a picture was the last thing drawn into. */
	@Inject(method = "clearDepthTexture", at = @At("HEAD"))
	private void pneumono$clearScreen(GpuTexture depth, double clearDepth, CallbackInfo info) {
		if (!PneumonoClient.BASELINE && Renderer.isRecording() && depth == Renderer.getInstance().getMainPass().getDepthAttachment()) Renderer.getInstance().getMainPass().rebindMainTarget();
	}

	@Inject(method = "writeToBuffer", at = @At("HEAD"))
	private void pneumono$keepDrawn(GpuBufferSlice slice, ByteBuffer data, CallbackInfo info) {
		if (slice.buffer() instanceof BufferMemory.Access buffer) buffer.pneumono$beforeWrite(slice.offset(), data.remaining());
	}

	/** Reading a buffer waits for the graphics card, if that is still writing to it. */
	@Inject(method = "mapBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;ZZ)Lcom/mojang/blaze3d/buffers/GpuBuffer$MappedView;", at = @At("HEAD"))
	private void pneumono$waitForCopy(GpuBufferSlice slice, boolean read, boolean write, CallbackInfoReturnable<?> info) {
		if (slice.buffer() instanceof BufferMemory.Access buffer) buffer.pneumono$waitForCopy();
	}
}
