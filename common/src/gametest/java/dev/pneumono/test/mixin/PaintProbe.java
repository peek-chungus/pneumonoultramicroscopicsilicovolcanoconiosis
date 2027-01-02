package dev.pneumono.test.mixin;

import dev.pneumono.client.gui.Paint;
import dev.pneumono.test.Drawn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The smooth letters and shapes do not go through Draw one by one. */
@Mixin(value = Paint.class, remap = false)
abstract class PaintProbe {
	@Shadow public abstract float width(String text, float size, boolean bold);

	@Inject(method = "text", at = @At("HEAD"))
	private void pneumono$text(String text, float x, float middle, float size, boolean bold, int color, CallbackInfoReturnable<Float> info) {
		// The shadow of the name is not there to be read.
		if (color >>> 24 >= 128) Drawn.text(text, x, middle - size * 0.36F, x + width(text, size, bold), middle + size * 0.36F);
	}

	@Inject(method = "round(FFFFFII)V", at = @At("HEAD"))
	private void pneumono$round(float x, float y, float width, float height, float corner, int top, int bottom, CallbackInfo info) {
		Drawn.fill(x, y, x + width, y + height, top & bottom);
	}

	/** Texts in the game's own font are kept until here, and were seen before. */
	@Inject(method = "done", at = @At("HEAD"))
	private void pneumono$start(CallbackInfo info) {
		Drawn.seenBefore = true;
		Drawn.painted++;
	}

	@Inject(method = "done", at = @At("RETURN"))
	private void pneumono$end(CallbackInfo info) {
		Drawn.seenBefore = false;
	}
}
