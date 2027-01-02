package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The creative inventory drops items by itself. */
@Mixin(CreativeModeInventoryScreen.class)
abstract class AntiDropCreativeMixin {
	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
	private void pneumono$keep(Slot slot, int index, int button, ClickType type, CallbackInfo info) {
		if (Modules.ANTI_DROP.stopsClick(Minecraft.getInstance().player, slot, index, type == ClickType.THROW, type == ClickType.PICKUP || type == ClickType.QUICK_MOVE)) info.cancel();
	}
}
