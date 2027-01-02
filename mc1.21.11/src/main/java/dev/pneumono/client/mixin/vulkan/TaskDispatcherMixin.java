package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WideView;
import dev.pneumono.client.vulkan.Moves;
import dev.pneumono.client.vulkan.Rebuilds;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.chunk.build.task.CompileResult;
import net.vulkanmod.render.chunk.build.task.TaskDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Whenever a part of the world got new faces, VulkanMod searched the whole world again for what is in view, 10,000 parts and more with a
 * far view. While you walk past water, that was nearly every frame, only because its faces were put in a new order. The search asks a
 * part no more than which of its sides can be seen through each other, whether it is empty and whether it has chests or the like. So
 * only when one of these has changed, a new search can find anything else than the last one.
 */
@Mixin(value = TaskDispatcher.class, remap = false)
abstract class TaskDispatcherMixin {
	@Unique private boolean pneumono$matters;

	@WrapOperation(method = "updateSections", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/build/task/TaskDispatcher;doSectionUpdate(Lnet/vulkanmod/render/chunk/build/task/CompileResult;)V"))
	private void pneumono$compare(TaskDispatcher self, CompileResult result, Operation<Void> update) {
		RenderSection section = result.renderSection;
		// VulkanMod uses the same object for the parts that leave the view on one side and those that come into view on the other. What was
		// made just before that is for the old place. It was drawn in the new one, until the right faces were ready.
		if (((Moves) result).pneumono$moves() != ((Moves) section).pneumono$moves() && !PneumonoClient.BASELINE) {
			result.renderedLayers.values().forEach(UploadBuffer::release);
			return;
		}
		long sides = section.getVisibility();
		boolean empty = section.isCompletelyEmpty(), chests = section.containsBlockEntities(), first = !section.isCompiled();
		update.call(self, result);
		if (sides != section.getVisibility() || empty != section.isCompletelyEmpty() || chests != section.containsBlockEntities()) {
			// A search that did not come this far would not come any farther now.
			Rebuilds search = ((Rebuilds.Has) WorldRenderer.getInstance()).pneumono$rebuilds();
			if (search == null) pneumono$matters = true;
			else if (search.pneumono$found(section)) {
				if (first) search.pneumono$newLand();
				else pneumono$matters = true;
			}
		}
	}

	@ModifyReturnValue(method = "updateSections", at = @At("RETURN"))
	private boolean pneumono$searchAgain(boolean updated) {
		if (!WideView.on()) return updated;
		Rebuilds search = ((Rebuilds.Has) WorldRenderer.getInstance()).pneumono$rebuilds();
		boolean matters = pneumono$matters || search != null && search.pneumono$lookBehind();
		pneumono$matters = false;
		return matters;
	}

	/** The game asks this to know whether all of the world is drawn. */
	@ModifyReturnValue(method = "isIdle", at = @At("RETURN"))
	private boolean pneumono$nothingWaits(boolean idle) {
		Rebuilds rebuilds = idle ? ((Rebuilds.Has) WorldRenderer.getInstance()).pneumono$rebuilds() : null;
		return idle && (rebuilds == null || !rebuilds.pneumono$waiting());
	}
}
