package dev.pneumono.test.mixin;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.test.Drawn;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Draw.class, remap = false)
abstract class DrawProbe {
	@Inject(method = {"text(Ljava/lang/String;III)V", "plainText(Ljava/lang/String;III)V"}, at = @At("HEAD"), require = 2)
	private void pneumono$text(String text, int x, int y, int color, CallbackInfo info) {
		Drawn.text(text, x, y);
	}

	@Inject(method = "plainText(Lnet/minecraft/network/chat/Component;III)V", at = @At("HEAD"), remap = true)
	private void pneumono$label(Component text, int x, int y, int color, CallbackInfo info) {
		Drawn.text(text.getString(), x, y);
	}

	@Inject(method = "centeredText", at = @At("HEAD"))
	private void pneumono$centered(String text, int x, int y, int color, CallbackInfo info) {
		Drawn.text(text, x - ((Draw) (Object) this).textWidth(text) / 2, y);
	}

	@Inject(method = "fill", at = @At("HEAD"))
	private void pneumono$fill(int x1, int y1, int x2, int y2, int color, CallbackInfo info) {
		Drawn.fill(x1, y1, x2, y2, color);
	}

	@Inject(method = "push", at = @At("HEAD"))
	private void pneumono$push(float x, float y, float scale, CallbackInfo info) {
		Drawn.push(x, y, scale);
	}

	@Inject(method = "pop", at = @At("HEAD"))
	private void pneumono$pop(CallbackInfo info) {
		Drawn.pop();
	}

	@Inject(method = "clip", at = @At("HEAD"))
	private void pneumono$clip(int x1, int y1, int x2, int y2, CallbackInfo info) {
		Drawn.clip(x1, y1, x2, y2);
	}

	@Inject(method = "unclip", at = @At("HEAD"))
	private void pneumono$unclip(CallbackInfo info) {
		Drawn.unclip();
	}
}
