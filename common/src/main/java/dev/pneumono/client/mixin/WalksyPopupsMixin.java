package dev.pneumono.client.mixin;

import dev.pneumono.client.KeptHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * The library of Walksy's mods draws its popups over the finished picture, and only in frames that work out the HUD. So they would be
 * missing in every frame that shows the last HUD again, and flash.
 */
@Pseudo
@Mixin(targets = "main.walksy.lib.core.toast.WLToastManager", remap = false)
abstract class WalksyPopupsMixin {
	@Inject(method = "beginFrame", at = @At("RETURN"))
	private void pneumono$inEveryFrame(CallbackInfoReturnable<List<?>> popups) {
		KeptHud.popups = !popups.getReturnValue().isEmpty();
	}
}
