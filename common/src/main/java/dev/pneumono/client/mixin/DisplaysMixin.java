package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.Displays;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Leaves out the displays that are not in view, see {@link Displays}. */
@Mixin(EntityRenderer.class)
abstract class DisplaysMixin {
	@ModifyReturnValue(method = "shouldRender", at = @At("RETURN"), require = 0)
	private boolean pneumono$inView(boolean drawn, @Local(argsOnly = true) Entity thing, @Local(argsOnly = true) Frustum view) {
		return drawn && !(thing instanceof Display display && Displays.outOfView(display, view));
	}

	@ModifyReturnValue(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"), require = 0)
	private EntityRenderState pneumono$measure(EntityRenderState drawn, @Local(argsOnly = true) Entity thing) {
		if (thing instanceof Display display) Displays.measure((EntityRenderer<?, ?>) (Object) this, display, drawn);
		return drawn;
	}
}
