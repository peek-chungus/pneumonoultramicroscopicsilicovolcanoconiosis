package dev.pneumono.test.mixin;

import dev.pneumono.test.KeepPlayingTest;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class NewLandProbe {
	@Inject(method = "allChanged", at = @At("HEAD"))
	private void pneumono$count(CallbackInfo info) {
		KeepPlayingTest.newLand++;
	}
}
