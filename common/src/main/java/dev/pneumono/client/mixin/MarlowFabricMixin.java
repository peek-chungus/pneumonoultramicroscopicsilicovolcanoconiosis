package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mods.PackMods;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.PlayPayloadHandler;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Marlow's Crystal Optimizer would tell every server that it is there, also while our tile has it switched off. */
@Pseudo
@Mixin(targets = "com.deathmotion.marlowcrystal.loader.fabric.MarlowCrystalFabric", remap = false)
abstract class MarlowFabricMixin {
	@WrapOperation(method = "registerListeners", at = @At(value = "INVOKE",
			target = "Lnet/fabricmc/fabric/api/client/networking/v1/ClientPlayNetworking;registerGlobalReceiver"))
	private static <T extends CustomPacketPayload> boolean pneumono$onlyWhileOn(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler, Operation<Boolean> original) {
		if (PneumonoClient.BASELINE) return original.call(type, handler);
		PackMods.CRYSTALS.servers.add(type, handler);
		return true;
	}
}
