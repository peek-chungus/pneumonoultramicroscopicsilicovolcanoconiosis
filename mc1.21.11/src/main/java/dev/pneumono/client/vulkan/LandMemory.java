package dev.pneumono.client.vulkan;

import net.vulkanmod.render.chunk.buffer.AreaBuffer;
import net.vulkanmod.render.chunk.buffer.DrawBuffers;
import net.vulkanmod.render.chunk.buffer.DrawParametersBuffer;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.vertex.TerrainRenderType;

/**
 * VulkanMod keeps the faces of 512 parts of the world in one piece of memory on the graphics card. When a part left the view or lost
 * all its faces of a kind, it forgot where they were, but not that the place is taken. So walking to and fro over the border of a chunk
 * took more and more memory: each time for a whole row of chunks at the edge of the view. It came back only once all 512 parts were
 * out of view. Render thread only.
 */
public final class LandMemory {
	private LandMemory() {}

	/** Gives back what a part has of one kind of faces, once no frame uses it any more. */
	public static void free(DrawBuffers land, int part, TerrainRenderType kind) {
		AreaBuffer faces = land.getAreaBuffer(kind), order = land.getIndexBuffer();
		boolean found = false;
		for (int side = 0; side < QuadFacing.COUNT; side++) {
			long place = DrawParametersBuffer.getParamsPtr(land.getDrawParamsPtr(), part, kind.ordinal(), side);
			int start = DrawParametersBuffer.getVertexOffset(place);
			// All sides are in one piece, one after the other, so only the first is where it starts.
			if (start != -1 && !found) {
				found = true;
				if (faces != null) faces.freeSegment(start);
			}
			// See-through faces are drawn from the farthest to the nearest. The order is kept apart.
			if (kind == TerrainRenderType.TRANSLUCENT && side == DrawBuffers.UNDEFINED_FACING_IDX && order != null && DrawParametersBuffer.getIndexCount(place) > 0) {
				order.freeSegment(DrawParametersBuffer.getFirstIndex(place));
			}
			DrawParametersBuffer.resetParameters(place);
		}
	}
}
