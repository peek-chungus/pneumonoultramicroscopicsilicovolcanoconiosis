package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.NewestMouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderSystem.class)
abstract class RenderSystemMixin {
	@Inject(method = "pollEvents", at = @At("HEAD"))
	private static void pneumono$catchUp(CallbackInfo info) {
		NewestMouse.catchUp();
	}

	@Inject(method = "pollEvents", at = @At("RETURN"))
	private static void pneumono$wasRead(CallbackInfo info) {
		NewestMouse.wasRead();
	}

	/** The game asks for input right before it hands over a picture and right after that. In a quick frame the second time is enough. */
	@WrapWithCondition(method = "flipFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;pollEvents()V", ordinal = 0))
	private static boolean pneumono$askOnce() {
		return !Modules.FAST_DRAWING.on() || !NewestMouse.isFresh(1_000_000);
	}
}
