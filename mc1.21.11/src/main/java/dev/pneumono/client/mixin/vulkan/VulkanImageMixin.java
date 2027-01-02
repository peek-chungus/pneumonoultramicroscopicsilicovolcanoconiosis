package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.vulkan.ModPictures;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = VulkanImage.class, remap = false)
abstract class VulkanImageMixin implements ModPictures.Picture {
	@Unique private boolean pneumono$fromBottom;

	@Override
	public boolean pneumono$fromBottom() {
		return pneumono$fromBottom;
	}

	@Override
	public void pneumono$setFromBottom() {
		pneumono$fromBottom = true;
	}
}
