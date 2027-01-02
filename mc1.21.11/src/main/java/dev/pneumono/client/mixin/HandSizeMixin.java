package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.pneumono.client.Modules;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A smaller shield or sword in the player's own hand. Those of other players keep their size, because it shows how they stand. */
@Mixin(ItemInHandRenderer.class)
abstract class HandSizeMixin {
	@Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
	private void pneumono$smaller(CallbackInfo info, @Local(argsOnly = true) ItemStack item, @Local(argsOnly = true) PoseStack pose) {
		float size = Modules.CLEAR_VIEW.handSize(item);
		if (size != 1) pose.scale(size, size, size);
	}
}
