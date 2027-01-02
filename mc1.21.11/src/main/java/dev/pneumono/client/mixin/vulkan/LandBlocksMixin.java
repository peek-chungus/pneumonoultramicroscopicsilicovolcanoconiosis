package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.pneumono.client.vulkan.HiddenParts;
import dev.pneumono.client.vulkan.LandBlocks;
import dev.pneumono.core.PartBlocks;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.build.renderer.BlockRenderer;
import net.vulkanmod.render.chunk.build.renderer.FluidRenderer;
import net.vulkanmod.render.chunk.build.task.BuildTask;
import net.vulkanmod.render.chunk.build.task.CompileResult;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Writes down which blocks get faces and which of them are solid, while a thread in the background makes the faces. See {@link HiddenParts}. */
@Mixin(value = BuildTask.class, remap = false)
abstract class LandBlocksMixin {
	@Unique private long[] pneumono$solid, pneumono$drawn;

	@WrapWithCondition(method = "compile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/VisGraph;setOpaque(Lnet/minecraft/core/BlockPos;)V", remap = true))
	private boolean pneumono$solid(VisGraph graph, BlockPos place) {
		if (HiddenParts.writesDown()) pneumono$solid = pneumono$with(pneumono$solid, place);
		return true;
	}

	@WrapWithCondition(method = "compile", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/build/renderer/BlockRenderer;renderBlock"))
	private boolean pneumono$block(BlockRenderer renderer, BlockState block, BlockPos place, Vector3f corner) {
		if (HiddenParts.writesDown()) pneumono$drawn = pneumono$with(pneumono$drawn, place);
		return true;
	}

	@WrapWithCondition(method = "compile", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/build/renderer/FluidRenderer;renderLiquid"))
	private boolean pneumono$water(FluidRenderer renderer, BlockState block, FluidState water, BlockPos place) {
		if (HiddenParts.writesDown()) pneumono$drawn = pneumono$with(pneumono$drawn, place);
		return true;
	}

	@Unique
	private static long[] pneumono$with(long[] blocks, BlockPos place) {
		if (blocks == null) blocks = new long[64];
		int bit = PartBlocks.bit(place.getX(), place.getY(), place.getZ());
		blocks[bit >> 6] |= 1L << bit;
		return blocks;
	}

	@ModifyReturnValue(method = "compile", at = @At("RETURN"))
	private CompileResult pneumono$handOver(CompileResult result) {
		if (HiddenParts.writesDown()) {
			RenderSection part = result.renderSection;
			((LandBlocks) result).pneumono$blocks(PartBlocks.of(part.xOffset() >> 4, part.yOffset() >> 4, part.zOffset() >> 4, pneumono$solid, pneumono$drawn));
		}
		return result;
	}
}
