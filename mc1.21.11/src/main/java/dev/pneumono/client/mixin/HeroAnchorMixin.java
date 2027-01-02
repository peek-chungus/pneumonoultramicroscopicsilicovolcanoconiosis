package dev.pneumono.client.mixin;

import dev.pneumono.client.mods.PackMods;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** All that Hero's Anchor Optimizer does is in the listener that it gives to Fabric. "Pass" is what that says when it does nothing. */
@Pseudo
@Mixin(targets = "hero.bane.herosanchoroptimizer.HerosAnchorOptimizer", remap = false)
abstract class HeroAnchorMixin {
	@Inject(method = "lambda$onInitializeClient$0", at = @At("HEAD"), cancellable = true)
	private static void pneumono$onlyIfSwitchedOn(CallbackInfoReturnable<InteractionResult> cir) {
		if (PackMods.ANCHORS.off()) cir.setReturnValue(InteractionResult.PASS);
	}
}
