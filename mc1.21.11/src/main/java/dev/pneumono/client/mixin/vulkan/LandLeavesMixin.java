package dev.pneumono.client.mixin.vulkan;

import dev.pneumono.client.vulkan.HiddenParts;
import net.vulkanmod.render.chunk.RenderSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderSection.class, remap = false)
abstract class LandLeavesMixin {
	@Inject(method = "setOrigin", at = @At("HEAD"))
	private void pneumono$leaves(CallbackInfo info) {
		HiddenParts.leaves((RenderSection) (Object) this);
	}
}
