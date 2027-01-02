package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.vulkanmod.render.chunk.build.renderer.BlockRenderer;
import net.vulkanmod.render.vertex.TerrainRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Makes trees solid again while "See-through leaves" is off. With its "Unique opaque layer", VulkanMod draws solid blocks together with
 * grass and flowers, and leaves out every pixel that is empty. The game shows those pixels of the leaves as dark green. It also skips the
 * faces between two leaves then, so with holes in them you could look right through whole trees. Now such leaves get a layer of their own.
 */
@Mixin(value = BlockRenderer.class, remap = false)
abstract class BlockRendererMixin {
	@ModifyExpressionValue(method = "renderBlock", at = @At(value = "INVOKE",
			target = "Lnet/vulkanmod/render/vertex/TerrainRenderType;getRemapped(Lnet/vulkanmod/render/vertex/TerrainRenderType;)Lnet/vulkanmod/render/vertex/TerrainRenderType;"))
	private TerrainRenderType pneumono$solidLeaves(TerrainRenderType kind, @Local(argsOnly = true) BlockState block) {
		if (!(block.getBlock() instanceof LeavesBlock) || PneumonoClient.BASELINE) return kind;
		return ItemBlockRenderTypes.getChunkRenderType(block) == ChunkSectionLayer.SOLID ? TerrainRenderType.SOLID : kind;
	}
}
