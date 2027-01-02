package dev.pneumono.client.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface ItemLayerAccessor {
	/** What draws a chest, a shield and so on. Null for items that only have a model. */
	@Accessor("specialRenderer")
	SpecialModelRenderer<?> pneumono$special();
}
