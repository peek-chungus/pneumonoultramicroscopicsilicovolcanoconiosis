package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mods.WalksyServers;
import main.walksy.lib.core.network.ServerHelloPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A server that asks which of Walksy's mods it can switch off gets those that are on. If it switches one off, that happens without the
 * popup about it, which the owner did not want. The mod's settings page still says so.
 */
@Pseudo
@Mixin(targets = "main.walksy.lib.core.network.ServerOptOuts", remap = false)
abstract class WalksyNamesMixin {
	@ModifyReturnValue(method = "hello", at = @At("RETURN"))
	private ServerHelloPayload pneumono$onlyThoseThatAreOn(ServerHelloPayload all) {
		return new ServerHelloPayload(all.mods().stream().filter(mod -> !WalksyServers.off(mod.modId())).toList());
	}

	@Inject(method = "notifyPlayer", at = @At("HEAD"), cancellable = true)
	private void pneumono$withoutPopup(CallbackInfo ci) {
		if (!PneumonoClient.BASELINE) ci.cancel();
	}
}
