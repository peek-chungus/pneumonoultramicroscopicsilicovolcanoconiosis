package dev.pneumono.client.platform;

import com.mojang.math.Transformation;
import dev.pneumono.client.Displays;
import dev.pneumono.client.mixin.SpecialBlocksAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** What {@link Displays} needs and what is different in each version. */
public final class DisplayParts {
	private DisplayParts() {}

	/** How far a display moves what it draws. */
	public static float away(Transformation look) {
		return look.getTranslation().length();
	}

	/** See {@link Displays#stretch}. */
	public static float stretch(Transformation look) {
		return Displays.stretch(look.getLeftRotation(), look.getScale(), look.getRightRotation());
	}

	/** Where everything is that a block draws. Null if nobody knows. */
	public static AABB size(BlockDisplayEntityRenderState drawn) {
		Minecraft minecraft = Minecraft.getInstance();
		BlockState block = drawn.blockRenderState.blockState();
		List<BakedQuad> faces = BlockFaces.CHANGED ? null : BlockFaces.quads(minecraft.getBlockRenderer().getBlockModel(block));
		if (faces == null) return null;
		AABB size = Displays.NOTHING;
		if (!faces.isEmpty() && block.getRenderShape() != RenderShape.INVISIBLE) {
			AABB.Builder box = new AABB.Builder();
			for (BakedQuad face : faces) for (int corner = 0; corner < BakedQuad.VERTEX_COUNT; corner++) box.include(face.position(corner));
			size = box.build();
		}
		// Chests, signs, beds and so on draw more than their model.
		SpecialModelRenderer<?> more = ((SpecialBlocksAccessor) minecraft.getModelManager().specialBlockModelRenderer()).pneumono$renderers().get(block.getBlock());
		if (more == null) return size;
		if (!Displays.exact(more)) return null;
		// Without any corners this box is endless, and then nobody knows.
		AABB.Builder box = new AABB.Builder();
		more.getExtents(box::include);
		return size == Displays.NOTHING ? box.build() : size.minmax(box.build());
	}

	/** Another one as soon as the game has loaded its models again. */
	public static Object models() {
		return Minecraft.getInstance().getModelManager().getMissingBlockStateModel();
	}
}
