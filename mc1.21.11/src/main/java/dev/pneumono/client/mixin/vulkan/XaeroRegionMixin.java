package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.CommandEncoder;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.MapPictures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.nio.ByteBuffer;

/** Turns the colors of Xaero's World Map into Vulkan's order and back, see {@link MapPictures}. */
@Pseudo
@Mixin(targets = "xaero.map.region.texture.RegionTexture", remap = false)
abstract class XaeroRegionMixin {
	@WrapOperation(method = "writeToUnpackPBO", at = @At(value = "INVOKE", remap = true,
			target = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Ljava/nio/ByteBuffer;)V"), require = 0)
	private void pneumono$toVulkan(CommandEncoder encoder, GpuBufferSlice to, ByteBuffer colors, Operation<Void> write) {
		if (PneumonoClient.BASELINE) write.call(encoder, to, colors);
		else MapPictures.fill(to, colors);
	}

	@ModifyArg(method = "uploadBufferHelper*", at = @At(value = "INVOKE", target = "Lxaero/map/region/texture/RegionTexture;onDownloadedBuffer(Ljava/nio/ByteBuffer;)V"), require = 0)
	private ByteBuffer pneumono$fromVulkan(ByteBuffer colors) {
		return colors == null || PneumonoClient.BASELINE ? colors : MapPictures.read(colors);
	}
}
