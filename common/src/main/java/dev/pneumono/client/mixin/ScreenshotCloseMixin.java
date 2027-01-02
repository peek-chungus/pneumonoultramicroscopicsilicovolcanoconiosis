package dev.pneumono.client.mixin;

import dev.pneumono.client.shots.PictureReader;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class ScreenshotCloseMixin {
	@Inject(method = "close", at = @At("HEAD"))
	private void pneumono$lastScreenshot(CallbackInfo info) {
		PictureReader.stop();
	}
}
