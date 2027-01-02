package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The creative inventory drops items by itself. */
@Mixin(CreativeModeInventoryScreen.class)
abstract class AntiDropCreativeMixin {
	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
	private void pneumono$keep(SlotWidget slot, int index, int button, ContainerInput type, CallbackInfo info) {
		if (Modules.ANTI_DROP.stopsClick(Minecraft.getInstance().player, slot == null ? null : slot.slot(), index, type == ContainerInput.THROW, type == ContainerInput.PICKUP || type == ContainerInput.QUICK_MOVE)) info.cancel();
	}
}
