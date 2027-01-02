package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.PneumonoClient;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.SectionGrid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The parts of the world in view lie in a grid that starts over at its end. A server sends one more row of chunks than are in view. When
 * such a row came or its light changed, VulkanMod did not see that it is outside, and made new faces for the row at the other end.
 */
@Mixin(value = SectionGrid.class, remap = false)
abstract class SectionGridMixin {
	@WrapWithCondition(method = "setDirty", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/RenderSection;setDirty(Z)V"))
	private boolean pneumono$isInView(RenderSection section, boolean player, @Local(argsOnly = true, ordinal = 0) int x, @Local(argsOnly = true, ordinal = 1) int y,
			@Local(argsOnly = true, ordinal = 2) int z) {
		return section.xOffset() == x << 4 && section.yOffset() == y << 4 && section.zOffset() == z << 4 || PneumonoClient.BASELINE;
	}
}
