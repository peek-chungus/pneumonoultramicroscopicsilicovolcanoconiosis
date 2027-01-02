package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.Modules;
import dev.pneumono.client.vulkan.ModPictures;
import net.vulkanmod.vulkan.shader.PipelineState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * VulkanMod makes a pipeline for every difference in the drawing state, even in settings that do nothing because what they belong
 * to is off. This sets those to zero, so that states that draw the same are the same. The first bits say if each part is on.
 */
@Mixin(value = PipelineState.class, remap = false)
abstract class PipelineStateMixin implements ModPictures.Rows {
	/** The first bit that VulkanMod has no use for. */
	@Unique private static final int pneumono$FROM_BOTTOM = 1 << PipelineState.AssemblyRasterState.CULL_MODE_OFFSET + PipelineState.AssemblyRasterState.CULL_MODE_BITS;
	@Shadow int assemblyRasterState;

	@ModifyReturnValue(method = "getDepthState", at = @At("RETURN"))
	private static int pneumono$noDepthTest(int state) {
		return (state & 1) == 0 && Modules.FEWER_FREEZES.on() ? 0 : state;
	}

	@ModifyReturnValue(method = "getBlendState", at = @At("RETURN"))
	private static int pneumono$noBlending(int state) {
		return (state & 1 << 24) == 0 && Modules.FEWER_FREEZES.on() ? 0 : state;
	}

	@ModifyReturnValue(method = "getLogicOpState", at = @At("RETURN"))
	private static int pneumono$noLogicOp(int state) {
		return (state & 1) == 0 && Modules.FEWER_FREEZES.on() ? 0 : state;
	}

	/** Corners go around the other way in {@link ModPictures these pictures}, so the graphics card has to be told, or it takes the back of everything for the front. */
	@ModifyReturnValue(method = "getAssemblyRasterState", at = @At("RETURN"))
	private static int pneumono$markFromBottom(int state) {
		return ModPictures.drawnFromBottom() ? state | pneumono$FROM_BOTTOM : state;
	}

	@Override
	public boolean pneumono$fromBottom() {
		return (assemblyRasterState & pneumono$FROM_BOTTOM) != 0;
	}
}
