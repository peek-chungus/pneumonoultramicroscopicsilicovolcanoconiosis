package dev.pneumono.client.mixin;

import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(BlockModelRenderState.class)
public interface BlockModelRenderStateAccessor {
	@Accessor("modelParts")
	List<BlockStateModelPart> pneumono$parts();

	@Accessor("transformation")
	Matrix4fc pneumono$place();

	/** Null if the block has no model, only a special renderer. */
	@Accessor("renderType")
	RenderType pneumono$layer();

	@Accessor("specialRenderer")
	SpecialModelRenderer<?> pneumono$special();

	@Accessor("specialRendererTransformation")
	Matrix4fc pneumono$specialPlace();
}
