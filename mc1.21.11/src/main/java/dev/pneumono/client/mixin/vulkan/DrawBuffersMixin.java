package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.LandMemory;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.buffer.DrawBuffers;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.vertex.TerrainRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;

/** New land fades in. VulkanMod works out how far for 512 parts of the world at a time, twice in every frame. This does it 250 times a second. */
@Mixin(value = DrawBuffers.class, remap = false)
abstract class DrawBuffersMixin {
	@Unique private static final int MILLIS = 4;
	@Shadow long latestBuildTime;
	@Shadow long lastFadeUpdate;

	@Inject(method = "updateFadeUniform", at = @At("HEAD"), cancellable = true)
	private void pneumono$inSteps(long time, int length, float speed, CallbackInfo info) {
		long passed = time - lastFadeUpdate;
		if (passed >= 0 && passed < MILLIS && latestBuildTime < lastFadeUpdate && Modules.FAST_DRAWING.on()) info.cancel();
	}

	/** The last glass or water here is gone. VulkanMod only frees the old faces if there are new ones, see {@link LandMemory}. */
	@Inject(method = "upload", at = @At("HEAD"))
	private void pneumono$noFacesLeft(RenderSection section, UploadBuffer faces, TerrainRenderType kind, CallbackInfo info) {
		if (PneumonoClient.BASELINE || faces.indexOnly) return;
		for (ByteBuffer side : faces.getVertexBuffers()) if (side != null) return;
		LandMemory.free((DrawBuffers) (Object) this, section.inAreaIndex, kind);
	}
}
