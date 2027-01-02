package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import dev.pneumono.client.vulkan.BufferMemory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Xaero's maps fill one buffer again and again within a frame. {@link BufferMemory} has to know when they begin again, because they only fill a part of it. */
@Pseudo
@Mixin(targets = "xaero.lib.client.graphics.DynamicImmediateGpuBuffer", remap = false)
abstract class XaeroBufferMixin {
	@ModifyReturnValue(method = "allocateSlice", at = @At("RETURN"), require = 0)
	private GpuBufferSlice pneumono$startOver(GpuBufferSlice slice) {
		if (slice.offset() == 0 && slice.buffer() instanceof BufferMemory.Access buffer) buffer.pneumono$startOver();
		return slice;
	}
}
