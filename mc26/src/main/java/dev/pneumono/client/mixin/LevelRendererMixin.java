package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.HiddenEdges;
import dev.pneumono.client.platform.WaypointLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	/** The game leaves out the step on top of everything when it has nothing for it. */
	@ModifyReturnValue(method = "frameHasAlwaysOnTopGizmos", at = @At("RETURN"))
	private boolean pneumono$waypointsOnTop(boolean has) {
		return has || WaypointLayer.onTop();
	}

	@ModifyExpressionValue(method = "submitBlockOutline", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;black(I)I"))
	private int pneumono$outline(int color) {
		return Modules.BLOCK_OUTLINE.on() ? Modules.BLOCK_OUTLINE.argb() : color;
	}

	/** The game's high contrast outline has its own color. The black border around it stays. */
	@ModifyExpressionValue(method = "submitBlockOutline", at = @At(value = "CONSTANT", args = "intValue=-11010079"))
	private int pneumono$highContrastOutline(int color) {
		return pneumono$outline(color);
	}

	/**
	 * Only the outline itself, not the wide black one behind it in high contrast. With "Improved transparency" the game sorts see-through things
	 * by how far away they are, and these lines can't take part in that. So they are not see-through then.
	 */
	@WrapOperation(method = "submitBlockOutline", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;submitHitOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/rendertype/RenderType;Lnet/minecraft/client/renderer/state/level/BlockOutlineRenderState;IFZ)V", ordinal = 1))
	private void pneumono$hiddenEdges(LevelRenderer renderer, PoseStack pose, SubmitNodeCollector collector, RenderType lines, BlockOutlineRenderState outline, int color, float width, boolean late, Operation<Void> submit) {
		if (Modules.BLOCK_OUTLINE.on() && Modules.BLOCK_OUTLINE.hidden.get()) {
			lines = HiddenEdges.LINES;
			if (Minecraft.getInstance().gameRenderer.useImprovedTransparency()) color |= 0xFF000000;
		}
		submit.call(renderer, pose, collector, lines, outline, color, width, late);
	}
}
