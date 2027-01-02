package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.renderer.WorldBorderRenderer;
import net.minecraft.client.renderer.state.WorldBorderRenderState;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game only makes the wall of a world border as far as the player can see, and makes it again every 16 blocks. VulkanMod left
 * that out. So the wall stayed where the player first saw it, and further along you bumped into something that you could not see.
 */
@Mixin(WorldBorderRenderer.class)
abstract class WorldBorderRendererMixin {
	@Shadow private boolean needsRebuild;
	@Unique private long pneumono$place = Long.MIN_VALUE;

	@Inject(method = "render", at = @At("HEAD"))
	private void pneumono$followPlayer(WorldBorderRenderState border, Vec3 camera, double reach, double height, CallbackInfo info) {
		long place = SectionPos.asLong(SectionPos.posToSectionCoord(camera.x), SectionPos.posToSectionCoord(camera.y), SectionPos.posToSectionCoord(camera.z));
		if (place == pneumono$place || PneumonoClient.BASELINE) return;
		pneumono$place = place;
		needsRebuild = true;
	}
}
