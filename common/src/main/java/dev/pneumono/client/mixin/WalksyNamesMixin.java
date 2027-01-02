package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.mods.WalksyServers;
import main.walksy.lib.core.network.ServerHelloPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** A server that asks which of Walksy's mods it can switch off gets those that are on. */
@Pseudo
@Mixin(targets = "main.walksy.lib.core.network.ServerOptOuts", remap = false)
abstract class WalksyNamesMixin {
	@ModifyReturnValue(method = "hello", at = @At("RETURN"))
	private ServerHelloPayload pneumono$onlyThoseThatAreOn(ServerHelloPayload all) {
		return new ServerHelloPayload(all.mods().stream().filter(mod -> !WalksyServers.off(mod.modId())).toList());
	}
}
