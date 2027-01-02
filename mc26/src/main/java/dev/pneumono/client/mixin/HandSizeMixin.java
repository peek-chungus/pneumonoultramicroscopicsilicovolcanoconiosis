package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.pneumono.client.Modules;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A smaller shield or sword in the player's own hand. Those of other players keep their size, because it shows how they stand. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandSizeMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void pneumono$smaller(CallbackInfo info, @Local(argsOnly = true) ItemStack item, @Local(argsOnly = true) PoseStack pose) {
		float size = Modules.CLEAR_VIEW.handSize(item);
		if (size != 1) pose.scale(size, size, size);
	}
}
