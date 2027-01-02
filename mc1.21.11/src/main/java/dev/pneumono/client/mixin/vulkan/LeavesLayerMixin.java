package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.PneumonoClient;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.vertex.TerrainRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** VulkanMod's "Unique opaque layer" does not draw the layer of solid blocks, because nothing is in it. Now leaves can be, see {@link BlockRendererMixin}. */
@Mixin(value = WorldRenderer.class, remap = false)
abstract class LeavesLayerMixin {
	@ModifyExpressionValue(method = "renderSectionLayer", at = @At(value = "INVOKE", target = "Ljava/util/Set;contains(Ljava/lang/Object;)Z"))
	private boolean pneumono$withLeaves(boolean drawn, @Local(argsOnly = true) TerrainRenderType kind) {
		return drawn || kind == TerrainRenderType.SOLID && !PneumonoClient.BASELINE;
	}
}
