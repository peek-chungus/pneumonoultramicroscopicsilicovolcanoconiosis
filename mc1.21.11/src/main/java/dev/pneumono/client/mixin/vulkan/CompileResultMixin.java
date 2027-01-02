package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.vulkan.Moves;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.build.task.CompileResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers for which part of the world the new faces are, see {@link TaskDispatcherMixin}. */
@Mixin(value = CompileResult.class, remap = false)
abstract class CompileResultMixin implements Moves {
	@Unique private int pneumono$moves;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void pneumono$remember(RenderSection section, boolean faces, CallbackInfo info) {
		pneumono$moves = ((Moves) section).pneumono$moves();
	}

	@Override
	public int pneumono$moves() {
		return pneumono$moves;
	}
}
