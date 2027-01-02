package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.MapPictures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;
import java.util.List;

/** Everything that Xaero's World Map does with OpenGL itself is in this one class of it, so {@link MapPictures} can do it instead. */
@Pseudo
@Mixin(targets = "xaero.map.graphics.OpenGlHelper", remap = false)
abstract class XaeroPicturesMixin {
	@Inject(method = "copyBGRAUnpackBufferToMapTexture", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$upload(GpuBuffer from, GpuTexture to, int level, TextureFormat format, int width, int height, int border, long offset, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		MapPictures.upload(from, offset, to, level, 0, 0, width, height);
		info.cancel();
	}

	@Inject(method = "copyBGRAUnpackBufferToSubMapTexture", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$uploadPart(GpuBuffer from, GpuTexture to, int level, int x, int y, int width, int height, long offset, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		MapPictures.upload(from, offset, to, level, x, y, width, height);
		info.cancel();
	}

	@Inject(method = "uploadBGRABufferToMapTexture", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$uploadColors(ByteBuffer from, GpuTexture to, TextureFormat format, int width, int height, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		MapPictures.upload(from, to, width, height);
		info.cancel();
	}

	@Inject(method = "copyTextureToBGRAPackBuffer", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$copy(GpuTexture from, GpuBuffer to, long offset, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		MapPictures.copy(from, to, offset);
		info.cancel();
	}

	@Inject(method = "downloadMapTextureToBGRABuffer", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$download(GpuTexture from, ByteBuffer to, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		MapPictures.download(from, to);
		info.cancel();
	}

	/** It only deleted old pictures with OpenGL, so they piled up, and from 640 on it waited for them to become fewer forever. */
	@ModifyExpressionValue(method = "deleteTextures", at = @At(value = "INVOKE", target = "Lxaero/map/graphics/OpenGlHelper;isUsingOpenGL()Z"), require = 0)
	private static boolean pneumono$deletePictures(boolean openGl) {
		return openGl || !PneumonoClient.BASELINE;
	}

	@Inject(method = "deleteBuffers", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$deleteBuffers(List<GpuBuffer> buffers, int most, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		for (int i = 0; i < most && buffers != null && !buffers.isEmpty(); i++) buffers.removeLast().close();
		info.cancel();
	}
}
