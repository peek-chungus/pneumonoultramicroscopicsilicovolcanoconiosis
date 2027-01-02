package dev.pneumono.test.mixin;

import dev.pneumono.test.Sent;
import dev.pneumono.test.Work;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class FrameProbe {
	@Inject(method = "render", at = @At("HEAD"))
	private void pneumono$countFrame(CallbackInfo info) {
		Work.frames++;
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void pneumono$drawn(CallbackInfo info) {
		Sent.frameIsDrawn();
	}
}
