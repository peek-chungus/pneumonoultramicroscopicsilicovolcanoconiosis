package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WideView;
import dev.pneumono.client.vulkan.LandMemory;
import dev.pneumono.client.vulkan.Moves;
import dev.pneumono.client.vulkan.Rebuilds;
import net.vulkanmod.render.chunk.ChunkArea;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.vertex.TerrainRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives memory on the graphics card back, see {@link LandMemory}. */
@Mixin(value = RenderSection.class, remap = false)
abstract class RenderSectionMixin implements Moves {
	@Shadow private ChunkArea chunkArea;
	@Shadow public short inAreaIndex;
	/** Read by the threads that make the faces. */
	@Unique private volatile int pneumono$moves;

	/** This part of the world leaves the view, and the object is used for one that comes into view. */
	@Inject(method = "resetDrawParameters()V", at = @At("HEAD"))
	private void pneumono$leaves(CallbackInfo info) {
		pneumono$moves++;
		if (chunkArea == null || PneumonoClient.BASELINE) return;
		for (TerrainRenderType kind : TerrainRenderType.VALUES) LandMemory.free(chunkArea.getDrawBuffers(), inAreaIndex, kind);
	}

	/** VulkanMod frees something here, but counts in bytes where it should count in corners. That could even hit the faces of another part. */
	@Inject(method = "resetDrawParameters(Lnet/vulkanmod/render/vertex/TerrainRenderType;)V", at = @At("HEAD"))
	private void pneumono$losesAll(TerrainRenderType kind, CallbackInfo info) {
		if (!PneumonoClient.BASELINE) LandMemory.free(chunkArea.getDrawBuffers(), inAreaIndex, kind);
	}

	@Override
	public int pneumono$moves() {
		return pneumono$moves;
	}

	/** A search is only needed if it could find something new, see {@link Rebuilds}. */
	@WrapWithCondition(method = "setDirty", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/WorldRenderer;scheduleGraphUpdate()V"))
	private boolean pneumono$needsSearch(WorldRenderer world) {
		Rebuilds rebuilds = ((Rebuilds.Has) world).pneumono$rebuilds();
		if (rebuilds == null || !WideView.on()) return true;
		rebuilds.pneumono$marked((RenderSection) (Object) this);
		return false;
	}
}
