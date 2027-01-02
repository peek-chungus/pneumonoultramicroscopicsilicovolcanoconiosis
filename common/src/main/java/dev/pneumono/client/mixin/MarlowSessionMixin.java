package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mods.PackMods;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marlow's Crystal Optimizer does nothing on servers that do not want it. While our tile is off, that goes for all of them, and they are
 * not told about it either. A server that does not want it is still obeyed while the tile is on, only without
 * the line in chat about it, which the owner did not want.
 */
@Pseudo
@Mixin(targets = "com.deathmotion.marlowcrystal.network.ServerSession", remap = false)
abstract class MarlowSessionMixin {
	@ModifyReturnValue(method = "isOptedOut", at = @At("RETURN"))
	private boolean pneumono$offEverywhere(boolean optedOut) {
		return optedOut || PackMods.CRYSTALS.off();
	}

	@Inject(method = "joined", at = @At("HEAD"), cancellable = true)
	private void pneumono$noHello(CallbackInfo ci) {
		if (PackMods.CRYSTALS.off()) ci.cancel();
	}

	/** Whether the line in chat is still to come. */
	@ModifyReturnValue(method = "claimNotice", at = @At("RETURN"))
	private boolean pneumono$withoutLine(boolean first) {
		return first && PneumonoClient.BASELINE;
	}
}
