package dev.pneumono.client.mixin.vulkan;

import com.mojang.blaze3d.textures.GpuTexture;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.MapPictures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Both of Xaero's maps let OpenGL make the smaller versions of a picture, for the icons of mobs and for exported maps. */
@Pseudo
@Mixin(targets = {"xaero.common.graphics.OpenGlHelper", "xaero.map.graphics.OpenGlHelper"}, remap = false)
abstract class XaeroSmallerMixin {
	@Inject(method = "generateMipmaps", at = @At("HEAD"), cancellable = true, require = 0)
	private static void pneumono$makeSmaller(GpuTexture texture, CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		MapPictures.makeSmaller(texture);
		info.cancel();
	}
}
