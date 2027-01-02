package dev.pneumono.client.mixin;

import dev.pneumono.client.mods.PackMods;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The key of uku's Totem Counter shows a message even if nothing is counted. */
@Pseudo
@Mixin(targets = "net.uku3lig.totemcounter.TotemCounter", remap = false)
abstract class TotemResetMixin {
	@Inject(method = "resetPopCounter", at = @At("HEAD"), cancellable = true)
	private static void pneumono$onlyIfSwitchedOn(CallbackInfo ci) {
		if (PackMods.TOTEMS.hides()) ci.cancel();
	}
}
