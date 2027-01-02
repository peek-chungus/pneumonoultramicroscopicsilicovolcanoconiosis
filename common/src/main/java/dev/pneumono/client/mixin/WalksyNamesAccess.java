package dev.pneumono.client.mixin;

import main.walksy.lib.core.network.ServerHelloPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(targets = "main.walksy.lib.core.network.ServerOptOuts", remap = false)
interface WalksyNamesAccess {
	@Invoker(value = "hello", remap = false)
	ServerHelloPayload pneumono$names();
}
