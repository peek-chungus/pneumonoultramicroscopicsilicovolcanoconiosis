package dev.pneumono.client.mixin;

import dev.pneumono.client.PneumonoClient;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Fixes a mistake of the game that 26.4.1 no longer has: it only searches anew for what is in view every 8 blocks, also when the eyes go
 * into a block or out of one. Until then spectators and Freecam saw the sky under the ground. VulkanMod and Sodium search in their own
 * way and never get here.
 */
@Mixin(SectionOcclusionGraph.class)
abstract class SearchInBlocksMixin {
	/** Whether the last search left out what is hidden. */
	@Unique private boolean pneumono$leftOutHidden = true;

	@Shadow public abstract void invalidate();

	@Inject(method = "update", at = @At("HEAD"))
	private void pneumono$searchAnew(boolean leaveOutHidden, Camera camera, Frustum view, List<SectionRenderDispatcher.RenderSection> found, LongOpenHashSet empty, CallbackInfo info) {
		if (leaveOutHidden == pneumono$leftOutHidden) return;
		pneumono$leftOutHidden = leaveOutHidden;
		if (!PneumonoClient.BASELINE) invalidate();
	}
}
