package dev.pneumono.client.mixin;

import dev.pneumono.client.mods.PackMods;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every player and head gets its 3D layers here. Without them the game draws the flat ones. */
@Pseudo
@Mixin(targets = "dev.tr7zw.skinlayers.SkinUtil", remap = false)
abstract class SkinLayersMixin {
	@Inject(method = "setup3dLayers*", at = @At("HEAD"), cancellable = true)
	private static void pneumono$onlyIfSwitchedOn(CallbackInfoReturnable<Boolean> cir) {
		if (PackMods.SKINS.off()) cir.setReturnValue(false);
	}
}
