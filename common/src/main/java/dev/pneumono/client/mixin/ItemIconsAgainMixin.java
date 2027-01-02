package dev.pneumono.client.mixin;

import dev.pneumono.client.mods.WalksyMod;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game keeps the pictures of items until the GUI scale changes, so a green shield would stay in the hotbar after Shield Statuses was switched off. */
@Mixin(GuiRenderer.class)
abstract class ItemIconsAgainMixin {
	@Shadow private int cachedGuiScale;

	@Inject(method = "getGuiScaleInvalidatingItemAtlasIfChanged", at = @At("HEAD"))
	private void pneumono$newPictures(CallbackInfoReturnable<Integer> cir) {
		if (!WalksyMod.oldIcons) return;
		WalksyMod.oldIcons = false;
		cachedGuiScale = 0;
	}
}
