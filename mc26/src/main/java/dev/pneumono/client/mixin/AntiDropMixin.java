package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Locked items stay when the player drops them from the hand or an open inventory. The server is not asked. */
@Mixin(MultiPlayerGameMode.class)
abstract class AntiDropMixin {
	@Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
	private void pneumono$keepInHand(LocalPlayer player, boolean all, CallbackInfo info) {
		if (Modules.ANTI_DROP.stops(player.getMainHandItem())) info.cancel();
	}

	@Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
	private void pneumono$keepInInventory(int menu, int slot, int button, ContainerInput type, Player player, CallbackInfo info) {
		if (Modules.ANTI_DROP.stopsClick(player, slot, type == ContainerInput.THROW, type == ContainerInput.PICKUP || type == ContainerInput.QUICK_MOVE)) info.cancel();
	}
}
