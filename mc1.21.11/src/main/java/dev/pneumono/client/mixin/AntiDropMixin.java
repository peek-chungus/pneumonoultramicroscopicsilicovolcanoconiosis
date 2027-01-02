package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Locked items stay when the player drops them from an open inventory. The server is not asked. */
@Mixin(MultiPlayerGameMode.class)
abstract class AntiDropMixin {
	@Inject(method = "handleInventoryMouseClick", at = @At("HEAD"), cancellable = true)
	private void pneumono$keepInInventory(int menu, int slot, int button, ClickType type, Player player, CallbackInfo info) {
		if (Modules.ANTI_DROP.stopsClick(player, slot, type == ClickType.THROW, type == ClickType.PICKUP || type == ClickType.QUICK_MOVE)) info.cancel();
	}
}
