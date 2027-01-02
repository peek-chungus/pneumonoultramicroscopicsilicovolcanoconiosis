package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.vulkan.HiddenParts;
import dev.pneumono.client.vulkan.LandBlocks;
import dev.pneumono.core.PartBlocks;
import net.vulkanmod.render.chunk.build.task.CompileResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the blocks over in the moment in which their faces replace the old ones. */
@Mixin(value = CompileResult.class, remap = false)
abstract class LandBlocksResultMixin implements LandBlocks {
	@Unique private PartBlocks pneumono$blocks;

	@Override
	public void pneumono$blocks(PartBlocks blocks) {
		pneumono$blocks = blocks;
	}

	@Inject(method = "updateSection", at = @At("HEAD"))
	private void pneumono$handOver(CallbackInfo info) {
		if (pneumono$blocks != null) HiddenParts.built(pneumono$blocks);
	}
}
