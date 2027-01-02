package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pneumono.client.Displays;
import dev.pneumono.client.ItemSize;
import dev.pneumono.client.Modules;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;

/** Works out the size of an item from its outermost corners. See {@link ItemSize}. */
@Mixin(ItemStackRenderState.class)
abstract class ItemSizeMixin {
	/** Set only while the game wants the size. Another mod could want all corners for something else. */
	@Unique private boolean pneumono$size;

	@WrapOperation(method = "getModelBoundingBox", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;visitExtents(Ljava/util/function/Consumer;)V"), require = 0)
	private void pneumono$size(ItemStackRenderState item, Consumer<Vector3fc> corners, Operation<Void> visit) {
		pneumono$size = Modules.FAST_DRAWING.on() && RenderSystem.isOnRenderThread();
		visit.call(item, corners);
		pneumono$size = false;
	}

	@ModifyExpressionValue(method = "visitExtents", at = @At(value = "INVOKE", target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;"), require = 0)
	private Object pneumono$outermost(Object corners, @Local Matrix4f turn, @Local ItemStackRenderState.LayerRenderState layer) {
		SpecialModelRenderer<?> special = ((ItemLayerAccessor) layer).pneumono$special();
		ItemSize.parts++;
		if (!(corners instanceof Vector3fc[] known) || known.length == 0 || special != null && !Displays.exact(special)) ItemSize.unknown++;
		return pneumono$size && corners instanceof Vector3fc[] all ? ItemSize.outermost(all, turn) : corners;
	}
}
