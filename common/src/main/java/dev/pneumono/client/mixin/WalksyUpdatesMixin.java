package dev.pneumono.client.mixin;

import dev.pneumono.client.PneumonoClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The library of Walksy's mods asks Modrinth for updates in every start, and offers to put them into the mods folder. Our packs bring
 * their mods up to date themselves, and only to versions that were tested together.
 */
@Pseudo
@Mixin(targets = "main.walksy.lib.core.mods.remote.ModUpdates", remap = false)
abstract class WalksyUpdatesMixin {
	@Inject(method = "checkAll", at = @At("HEAD"), cancellable = true)
	private void pneumono$leaveThatToThePack(CallbackInfo ci) {
		if (!PneumonoClient.BASELINE) ci.cancel();
	}
}
