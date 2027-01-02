package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.vulkanmod.render.chunk.WorldRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VulkanMod looks only once how many smaller copies of the block textures there are, which it needs to draw land that is far away.
 * If there were none at first, because of a pack or the setting for them, the land flickered from then on, until the game was started again.
 */
@Mixin(TextureAtlas.class)
abstract class TextureAtlasMixin {
	@Shadow @Final private Identifier location;

	@Inject(method = "upload", at = @At("RETURN"))
	private void pneumono$lookAgain(CallbackInfo info) {
		WorldRenderer world = WorldRenderer.getInstance();
		if (world != null && location.equals(TextureAtlas.LOCATION_BLOCKS) && !PneumonoClient.BASELINE) world.resetSampler();
	}
}
