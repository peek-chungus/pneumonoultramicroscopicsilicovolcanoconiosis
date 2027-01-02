package dev.pneumono.client.mixin;

import dev.pneumono.client.mods.PackMods;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Status Effect Timer has no settings. This is all that it draws. */
@Pseudo
@Mixin(targets = "se.icus.mag.statuseffecttimer.StatusEffectTimerRenderer", remap = false)
abstract class StatusTimerMixin {
	@Inject(method = "drawStatusEffectOverlay", at = @At("HEAD"), cancellable = true)
	private void pneumono$onlyIfSwitchedOn(CallbackInfo ci) {
		if (PackMods.EFFECTS.off()) ci.cancel();
	}
}
