package dev.pneumono.client.mixin;

import dev.pneumono.client.Skins;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The big pictures of {@link Skins} go together with the game's small ones. In 1.21.11 the game takes care of both itself. */
@Mixin(SkinTextureDownloader.class)
abstract class SkinCloseMixin {
	@Inject(method = "close", at = @At("RETURN"))
	private void pneumono$close(CallbackInfo info) {
		Skins.close();
	}
}
