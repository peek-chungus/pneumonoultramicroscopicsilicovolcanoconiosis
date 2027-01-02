package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.pneumono.client.Modules;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectRendererMixin {
	@Inject(method = "buildFireQuad", at = @At("HEAD"))
	private static void pneumono$lowFire(TextureAtlasSprite sprite, VertexConsumer builder, Matrix4f pose, CallbackInfo info) {
		float drop = Modules.CLEAR_VIEW.fireDrop();
		if (drop != 0) pose.translate(0, -drop, 0);
	}

	/** The totem that flies to the camera when it saves the player. */
	@Inject(method = "renderItemActivationAnimation", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V", shift = At.Shift.AFTER))
	private void pneumono$smallerTotem(CallbackInfo info, @Local(argsOnly = true) PoseStack pose) {
		float size = Modules.CLEAR_VIEW.size(Modules.CLEAR_VIEW.totem);
		if (size != 1) pose.scale(size, size, size);
	}
}
