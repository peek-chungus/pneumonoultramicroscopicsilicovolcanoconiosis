package dev.pneumono.client.platform;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.pneumono.client.BackFaces;
import dev.pneumono.client.Corners;
import dev.pneumono.client.ItemFaces;
import dev.pneumono.client.OtherMods;
import dev.pneumono.client.mixin.MultiPartModelAccessor;
import dev.pneumono.client.mixin.WeightedVariantsAccessor;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModelPart;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.block.model.SimpleModelWrapper;
import net.minecraft.client.renderer.block.model.SingleVariant;
import net.minecraft.client.renderer.block.model.multipart.MultiPartModel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.QuadCollection;
import net.minecraft.client.resources.model.WeightedVariants;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Blocks that are not part of the ground, like item frames, lit TNT and what servers build out of block displays. Mods can change
 * models, so Fabric has the faces of every such block made again in every frame. The game's own models always look the same, so
 * their faces are only looked up once, and {@link ItemFaces} writes them in one go. Render thread only.
 */
public final class BlockFaces {
	/** A model as the game has it, which remembers its faces. */
	public interface Model {
		/** See {@link #of}. */
		ItemFaces.Face[] pneumono$faces();
	}

	/** Whether Fabric rounds the way the faces of such a block point to a byte, like Sodium. Not in this version. */
	public static final boolean ROUNDED = false;
	static final boolean CHANGED = OtherMods.change(ModelBlockRenderer.class);
	private static final Direction[] SIDES = Direction.values();
	/** The game has one color for all faces that get one, whatever their number is. No block in the game has a higher number. */
	private static final int[] TINTS = new int[4];

	private BlockFaces() {}

	/** Whether the model always looks the same. */
	public static boolean plain(BlockStateModel model) {
		return model instanceof Model known && known.pneumono$faces() != null;
	}

	/** All faces in the order of the game, or null if a mod has to draw them. */
	public static ItemFaces.Face[] of(BlockStateModel model) {
		List<BakedQuad> quads = quads(model);
		if (quads == null) return null;
		ItemFaces.Face[] faces = quads.stream().map(quad -> ((ItemFaces.Quad) (Object) quad).pneumono$face()).toArray(ItemFaces.Face[]::new);
		for (ItemFaces.Face face : faces) if (face.moves() || face.tint() >= TINTS.length) return null;
		return faces;
	}

	/** The same as the game has them, or null if it is a model of another mod. */
	static List<BakedQuad> quads(BlockStateModel model) {
		List<BakedQuad> quads = new ArrayList<>();
		return add(model, RandomSource.create(42), quads) ? quads : null;
	}

	/** Chooses the parts in the same way as the game. */
	private static boolean add(BlockStateModel model, RandomSource random, List<BakedQuad> to) {
		if (model.getClass() == SingleVariant.class) return add(model.collectParts(random).getFirst(), to);
		if (model.getClass() == WeightedVariants.class) return add(((WeightedVariantsAccessor) model).pneumono$list().getRandomOrThrow(random), random, to);
		if (model.getClass() != MultiPartModel.class) return false;
		MultiPartModelAccessor whole = (MultiPartModelAccessor) model;
		if (whole.pneumono$models() == null) model.collectParts(RandomSource.create(0));
		long seed = random.nextLong();
		for (BlockStateModel part : whole.pneumono$models()) {
			random.setSeed(seed);
			if (!add(part, random, to)) return false;
		}
		return true;
	}

	private static boolean add(BlockModelPart part, List<BakedQuad> to) {
		if (!(part instanceof SimpleModelWrapper simple) || simple.quads().getClass() != QuadCollection.class) return false;
		for (Direction side : SIDES) to.addAll(simple.getQuads(side));
		to.addAll(simple.getQuads(null));
		return true;
	}

	/** Writes a block. False if the game has to do that. */
	public static boolean write(PoseStack.Pose pose, VertexConsumer out, BlockStateModel model, float r, float g, float b, int light, int overlay, RenderType type) {
		if (CHANGED || !ItemFaces.on() || !(model instanceof Model known) || !(out instanceof Corners.Room room) || room.pneumono$corner() != Corners.WHOLE) return false;
		ItemFaces.Face[] faces = known.pneumono$faces();
		if (faces == null) return false;
		boolean culled = type.pipeline().isCull() && type.pipeline().getVertexShader().getNamespace().equals("minecraft") && BackFaces.start(pose.pose());
		for (ItemFaces.Face face : faces) ItemFaces.add(face, culled);
		if (!ItemFaces.any()) return true;
		Arrays.fill(TINTS, ARGB.scaleRGB(-1, r, g, b));
		ItemFaces.writeBlock(room, pose, light, overlay, TINTS);
		return true;
	}
}
