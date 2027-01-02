package dev.pneumono.client.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Cutout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.component.DataComponents;
import org.joml.Matrix4f;

/** Draws what the player wears from the client, on their own body only. */
public final class CosmeticsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public CosmeticsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector to, int light, AvatarRenderState state, float turn, float nod) {
		boolean wings = Modules.WINGS.on(), pet = Modules.PET.on();
		if (!wings && !pet || state.isInvisible || state.isSpectator) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || state.id != mc.player.getId()) return;
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0);
		pose.pushPose();
		getParentModel().body.translateAndRotate(pose);
		// An elytra has wings already.
		if (wings && !state.chestEquipment.has(DataComponents.GLIDER)) Modules.WINGS.place(state.ageInTicks, state.walkAnimationSpeed, (shape, at) -> draw(shape, at, pose, to, light, overlay));
		if (pet) draw(Modules.PET.shape(), Modules.PET.place(state.ageInTicks), pose, to, light, overlay);
		pose.popPose();
	}

	private static void draw(Shape shape, Matrix4f at, PoseStack pose, SubmitNodeCollector to, int light, int overlay) {
		pose.pushPose();
		pose.mulPose(at);
		to.submitCustomGeometry(pose, Cutout.of(shape.picture), (place, buffer) -> shape.draw(place, buffer, light, overlay));
		pose.popPose();
	}
}
