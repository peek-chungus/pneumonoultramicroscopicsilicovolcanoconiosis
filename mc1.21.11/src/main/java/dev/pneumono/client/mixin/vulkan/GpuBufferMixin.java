package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBuffer;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.BufferMemory;
import net.vulkanmod.render.engine.VkGpuBuffer;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

@Mixin(value = VkGpuBuffer.class, remap = false)
abstract class GpuBufferMixin extends GpuBuffer implements BufferMemory.Access {
	@Unique private static final int SHARED = USAGE_MAP_READ | USAGE_MAP_WRITE | USAGE_HINT_CLIENT_STORAGE;
	@Unique private BufferMemory pneumono$memory;
	@Unique private boolean pneumono$filled, pneumono$startOver;
	/** The frame plus one, so that 0 is never. */
	@Unique private int pneumono$copied;
	@Shadow Buffer buffer;

	private GpuBufferMixin(int usage, long size) {
		super(usage, size);
	}

	/** The game allows a buffer without a name, but this crashed. */
	@WrapOperation(method = "<init>(Lnet/vulkanmod/render/engine/VkDebugLabel;Ljava/util/function/Supplier;IJ)V", at = @At(value = "INVOKE", target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;"))
	private Object pneumono$noName(Supplier<?> name, Operation<Object> get) {
		return name == null && !PneumonoClient.BASELINE ? null : get.call(name);
	}

	/** Memory that the processor reads or writes itself has to stay, because a mod may hold on to its place. */
	@Override
	public void pneumono$beforeWrite(long offset, int size) {
		if (PneumonoClient.BASELINE || (usage() & SHARED) != 0) return;
		if (pneumono$filled && (pneumono$startOver || offset == 0 && size == size())) {
			if (pneumono$memory == null) pneumono$memory = new BufferMemory();
			buffer = pneumono$memory.swap(buffer);
		}
		pneumono$filled = true;
		pneumono$startOver = false;
	}

	@Override
	public void pneumono$startOver() {
		pneumono$startOver = true;
	}

	@Override
	public void pneumono$copiedTo() {
		pneumono$copied = BufferMemory.frame() + 1;
	}

	@Override
	public void pneumono$waitForCopy() {
		if (pneumono$copied == 0) return;
		BufferMemory.waitFor(pneumono$copied - 1);
		pneumono$copied = 0;
	}

	@Inject(method = "close", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/vulkan/memory/MemoryManager;addToFreeable(Lnet/vulkanmod/vulkan/memory/buffer/Buffer;)V"))
	private void pneumono$freeSpares(CallbackInfo info) {
		if (pneumono$memory != null) pneumono$memory.free();
	}
}
