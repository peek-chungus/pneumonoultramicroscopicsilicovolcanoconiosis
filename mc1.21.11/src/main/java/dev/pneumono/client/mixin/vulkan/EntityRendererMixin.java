package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.BackFaces;
import dev.pneumono.client.vulkan.MobsInView;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
	/**
	 * VulkanMod changes the same calls. This one gets to answer in its place, see {@link MobsInView}. Beryl also asks for its shadows, and those
	 * come from outside of the view, so next to it everything stays that VulkanMod lets through.
	 */
	@WrapOperation(method = "shouldRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/culling/Frustum;isVisible(Lnet/minecraft/world/phys/AABB;)Z"))
	private boolean pneumono$inView(Frustum view, AABB box, Operation<Boolean> original, @Local(argsOnly = true) Entity thing) {
		if (!MobsInView.on()) return original.call(view, box);
		return BackFaces.SHADERS && original.call(view, box) || MobsInView.test(view, box, thing);
	}
}
