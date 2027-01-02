package dev.pneumono.client.mixin.vulkan;

import com.mojang.blaze3d.textures.GpuTexture;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.MapPictures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Both of Xaero's maps draw all their pictures in one go and ask OpenGL to change the texture in between. Without OpenGL they gave up there. */
@Pseudo
@Mixin(targets = {"xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider", "xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider"}, remap = false)
abstract class XaeroTexturesMixin {
	@Inject(method = "defaultTextureBind", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$bind(GpuTexture texture, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		if (texture != null) MapPictures.bind(texture);
		info.cancel();
	}
}
