package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.pneumono.client.BackFaces;
import dev.pneumono.client.Corners;
import dev.pneumono.client.ItemFaces;
import dev.pneumono.client.mixin.MultiPartModelAccessor;
import dev.pneumono.client.mixin.RenderTypeAccessor;
import dev.pneumono.client.mixin.WeightedVariantsAccessor;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.WeightedVariants;
import net.minecraft.client.renderer.block.dispatch.multipart.MultiPartModel;
import net.minecraft.client.renderer.feature.BlockModelFeatureRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Blocks that are not part of the ground, like item frames, lit TNT and what servers build out of block displays. Mods can change
 * models, so Fabric has the faces of every such block made again in every frame. The game's own models always look the same, so
 * their faces are only looked up once, and {@link ItemFaces} writes them in one go. Render thread only.
 */
public final class BlockFaces {
	/** A part of a model as the game has it, which remembers its faces. */
	public interface Part {
		/** See {@link #of}. */
		ItemFaces.Face[] pneumono$faces();
	}

	/** Whether Fabric rounds the way the faces of such a block point to a byte, like Sodium. It does since it collects the faces first. */
	public static final boolean ROUNDED = true;
	private static final Direction[] SIDES = Direction.values();
	/** Stands for a part with a picture that moves. The game writes its faces one by one, because Sodium has to see them, see {@link ItemFaces.Face#moves}. */
	private static final ItemFaces.Face[] MOVES = {};

	private BlockFaces() {}

	/** The parts of a model that always looks the same, or null if it is one of another mod. */
	public static List<BlockStateModelPart> parts(BlockStateModel model, long seed) {
		List<BlockStateModelPart> parts = new ArrayList<>();
		return add(model, RandomSource.create(seed), parts) ? parts : null;
	}

	/** Chooses the parts in the same way as the game. */
	private static boolean add(BlockStateModel model, RandomSource random, List<BlockStateModelPart> to) {
		if (model.getClass() == SingleVariant.class) {
			model.collectParts(random, to);
			return to.getLast() instanceof Part part && part.pneumono$faces() != null;
		}
		if (model.getClass() == WeightedVariants.class) return add(((WeightedVariantsAccessor) model).pneumono$list().getRandomOrThrow(random), random, to);
		if (model.getClass() != MultiPartModel.class) return false;
		MultiPartModelAccessor whole = (MultiPartModelAccessor) model;
		if (whole.pneumono$models() == null) model.collectParts(RandomSource.create(0), new ArrayList<>());
		long seed = random.nextLong();
		for (BlockStateModel part : whole.pneumono$models()) {
			random.setSeed(seed);
			if (!add(part, random, to)) return false;
		}
		return true;
	}

	/** All faces in the order of the game, or null if a mod has to draw them. */
	public static ItemFaces.Face[] of(QuadCollection quads) {
		if (quads.getClass() != QuadCollection.class) return null;
		List<ItemFaces.Face> faces = new ArrayList<>();
		for (Direction side : SIDES) for (BakedQuad quad : quads.getQuads(side)) faces.add(((ItemFaces.Quad) (Object) quad).pneumono$face());
		for (BakedQuad quad : quads.getQuads(null)) faces.add(((ItemFaces.Quad) (Object) quad).pneumono$face());
		for (ItemFaces.Face face : faces) if (face.moves()) return MOVES;
		return faces.toArray(new ItemFaces.Face[0]);
	}

	/** The same as the game has them, or null if a mod has to draw them. */
	static List<BakedQuad> quads(BlockStateModelPart part) {
		if (!(part instanceof Part known) || known.pneumono$faces() == null) return null;
		List<BakedQuad> quads = new ArrayList<>();
		for (Direction side : SIDES) quads.addAll(part.getQuads(side));
		quads.addAll(part.getQuads(null));
		return quads;
	}

	/** Whether this part has a picture that moves. */
	public static boolean moves(BlockStateModelPart part) {
		return part instanceof Part known && known.pneumono$faces() == MOVES;
	}

	/** Writes one part of a block. False if the game has to do that. */
	public static boolean write(BlockStateModelPart part, BlockModelFeatureRenderer.Submit block, VertexConsumer out) {
		if (!ItemFaces.on() || block.tintColor() != -1 || !(part instanceof Part known) || !(out instanceof Corners.Room room) || room.pneumono$corner() != Corners.WHOLE) return false;
		ItemFaces.Face[] faces = known.pneumono$faces();
		if (faces == null || faces == MOVES) return false;
		RenderPipeline pipeline = ((RenderTypeAccessor) block.renderType()).pneumono$pipeline();
		boolean culled = pipeline.isCull() && pipeline.getLocation().getNamespace().equals("minecraft") && BackFaces.start(block.pose().pose());
		for (ItemFaces.Face face : faces) ItemFaces.add(face, culled);
		if (ItemFaces.any()) ItemFaces.writeBlock(room, block.pose(), block.lightCoords(), block.overlayCoords(), block.tintLayers());
		return true;
	}
}
