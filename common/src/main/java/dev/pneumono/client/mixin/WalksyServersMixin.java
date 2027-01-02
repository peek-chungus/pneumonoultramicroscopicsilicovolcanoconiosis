package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mods.WalksyServers;
import main.walksy.lib.core.network.ServerOptOuts;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.PlayPayloadHandler;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link WalksyServers}. If the player adds another mod that servers can switch off, the library always tells them that it is there, as it does without us. */
@Pseudo
@Mixin(targets = "main.walksy.lib.core.network.ServerControlNetworking", remap = false)
abstract class WalksyServersMixin {
	@Shadow @Final private ServerOptOuts optOuts;
	@Shadow private boolean helloSent;

	@WrapOperation(method = "register", at = @At(value = "INVOKE",
			target = "Lnet/fabricmc/fabric/api/client/networking/v1/ClientPlayNetworking;registerGlobalReceiver"))
	private <T extends CustomPacketPayload> boolean pneumono$onlyWhileOn(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler, Operation<Boolean> original) {
		if (PneumonoClient.BASELINE) return original.call(type, handler);
		WalksyServers.namesAgain = () -> {
			if (helloSent) ClientPlayNetworking.send(((WalksyNamesAccess) (Object) optOuts).pneumono$names());
		};
		if (!optOuts.all().stream().allMatch(row -> WalksyServers.ours(row.modId()))) return original.call(type, handler);
		WalksyServers.LIBRARY.add(type, handler);
		return true;
	}
}
