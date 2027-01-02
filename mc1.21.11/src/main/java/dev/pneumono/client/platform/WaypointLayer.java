package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.pneumono.client.shaders.Shaders;
import dev.pneumono.client.waypoint.WaypointDrawing;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Where the waypoints come into the picture: after the land and the water. */
public final class WaypointLayer {
	/** Made the first time that there is a waypoint. */
	private static final class OnTop {
		private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath("pneumono", "pipeline/waypoint_sides")).withCull(false)
				.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).build();
		static final RenderType SIDES = RenderType.create("pneumono_waypoint_sides", RenderSetup.builder(PIPELINE).setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET).createRenderSetup());

		static {
			Shaders.drawsShapes(PIPELINE);
		}
	}

	private WaypointLayer() {}

	public static void register() {
		WorldRenderEvents.END_MAIN.register(context -> {
			if (!WaypointDrawing.prepare()) return;
			boolean onTop = WaypointDrawing.throughWalls();
			MultiBufferSource buffers = context.consumers();
			PoseStack.Pose pose = context.matrices().last();
			// One after the other: asking for the second draws the first.
			WaypointDrawing.sides(pose, buffers.getBuffer(onTop ? OnTop.SIDES : RenderTypes.debugFilledBox()));
			WaypointDrawing.edges(pose, buffers.getBuffer(onTop ? HiddenEdges.LINES : RenderTypes.linesTranslucent()));
		});
	}
}
