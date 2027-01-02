package dev.pneumono.client.mixin;

import net.minecraft.client.renderer.SpecialBlockModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** The blocks that draw more than their model, for {@link dev.pneumono.client.platform.DisplayParts}. */
@Mixin(SpecialBlockModelRenderer.class)
public interface SpecialBlocksAccessor {
	@Accessor("renderers")
	Map<Block, SpecialModelRenderer<?>> pneumono$renderers();
}
