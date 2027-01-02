package dev.pneumono.client.platform;

import com.mojang.math.Transformation;
import dev.pneumono.client.Displays;
import dev.pneumono.client.mixin.BlockModelRenderStateAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.List;

/** What {@link Displays} needs and what is different in each version. */
public final class DisplayParts {
	private DisplayParts() {}

	/** How far a display moves what it draws. */
	public static float away(Transformation look) {
		return look.translation().length();
	}

	/** See {@link Displays#stretch}. */
	public static float stretch(Transformation look) {
		return Displays.stretch(look.leftRotation(), look.scale(), look.rightRotation());
	}

	/** Where everything is that a block draws. Null if nobody knows. */
	public static AABB size(BlockDisplayEntityRenderState drawn) {
		BlockModelRenderStateAccessor block = (BlockModelRenderStateAccessor) drawn.blockModel;
		AABB size = block.pneumono$layer() == null ? Displays.NOTHING : size(block.pneumono$parts(), block.pneumono$place());
		// Chests, signs, heads and so on.
		SpecialModelRenderer<?> more = block.pneumono$special();
		if (more == null || size == null) return size;
		if (!Displays.exact(more)) return null;
		// Without any corners this box is endless, and then nobody knows.
		AABB.Builder box = new AABB.Builder();
		Matrix4fc place = block.pneumono$specialPlace();
		more.getExtents(corner -> box.include(place == null ? corner : place.transformPosition(new Vector3f(corner))));
		return size == Displays.NOTHING ? box.build() : size.minmax(box.build());
	}

	private static AABB size(List<BlockStateModelPart> parts, Matrix4fc place) {
		// Models that a mod can change have no parts, because Fabric collects their faces.
		if (parts == null || parts.isEmpty()) return null;
		AABB.Builder box = new AABB.Builder();
		Vector3f corner = new Vector3f();
		boolean any = false;
		for (BlockStateModelPart part : parts) {
			List<BakedQuad> faces = BlockFaces.quads(part);
			if (faces == null) return null;
			for (BakedQuad face : faces) {
				any = true;
				for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
					corner.set(face.position(i));
					box.include(place == null ? corner : place.transformPosition(corner));
				}
			}
		}
		return any ? box.build() : Displays.NOTHING;
	}

	/** Another one as soon as the game has loaded its models again. */
	public static Object models() {
		return Minecraft.getInstance().getModelManager().getBlockModelSet();
	}
}
