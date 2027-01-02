package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.pneumono.client.vulkan.HiddenParts;
import net.minecraft.world.level.Level;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.SectionGrid;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.build.task.TaskDispatcher;
import net.vulkanmod.render.chunk.graph.SectionGraph;
import net.vulkanmod.render.chunk.util.StaticQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leaves hidden land out of the list of what to draw, see {@link HiddenParts}. The search itself goes on through it as before. */
@Mixin(value = SectionGraph.class, remap = false)
abstract class HiddenLandMixin {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void pneumono$newWorld(Level level, SectionGrid grid, TaskDispatcher builders, CallbackInfo info) {
		HiddenParts.newWorld(level, WorldRenderer.getInstance().getRenderDistance());
	}

	@Inject(method = "update", at = @At("HEAD"))
	private void pneumono$search(CallbackInfo info) {
		HiddenParts.search();
	}

	@Inject(method = "updateRenderChunks", at = @At("HEAD"))
	private void pneumono$leaveOut(CallbackInfo info) {
		HiddenParts.leaveOut();
	}

	@WrapWithCondition(method = "updateRenderChunks", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/util/StaticQueue;add"))
	private boolean pneumono$isInSight(StaticQueue<Object> list, Object part) {
		return !HiddenParts.hides((RenderSection) part);
	}
}
