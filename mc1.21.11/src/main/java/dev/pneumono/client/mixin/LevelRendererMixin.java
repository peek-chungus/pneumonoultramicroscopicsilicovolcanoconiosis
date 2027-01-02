package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.Modules;
import dev.pneumono.client.camera.OwnCamera;
import dev.pneumono.client.platform.HiddenEdges;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	@ModifyExpressionValue(method = "renderBlockOutline", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;black(I)I"))
	private int pneumono$outline(int color) {
		return Modules.BLOCK_OUTLINE.on() ? Modules.BLOCK_OUTLINE.argb() : color;
	}

	/** The game's high contrast outline has its own color. The black border around it stays. */
	@ModifyExpressionValue(method = "renderBlockOutline", at = @At(value = "CONSTANT", args = "intValue=-11010079"))
	private int pneumono$highContrastOutline(int color) {
		return pneumono$outline(color);
	}

	/** Only the outline itself, not the wide black one behind it in high contrast. */
	@ModifyExpressionValue(method = "renderBlockOutline", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;lines()Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private RenderType pneumono$hiddenEdges(RenderType lines) {
		return Modules.BLOCK_OUTLINE.on() && Modules.BLOCK_OUTLINE.hidden.get() ? HiddenEdges.LINES : lines;
	}

	/** Inside of a block, spectators see the world and others would see nearly nothing. VulkanMod and Sodium get the answer from here too. */
	@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
	private boolean pneumono$seeFromBlocks(boolean spectator) {
		return spectator || OwnCamera.throughBlocks();
	}
}
