package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Locked items stay in the hand. False is what the game gets for an empty hand, so the arm does not swing either. */
@Mixin(LocalPlayer.class)
abstract class AntiDropHandMixin {
	@Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
	private void pneumono$keepInHand(boolean all, CallbackInfoReturnable<Boolean> info) {
		if (Modules.ANTI_DROP.stops(((LocalPlayer) (Object) this).getMainHandItem())) info.setReturnValue(false);
	}
}
