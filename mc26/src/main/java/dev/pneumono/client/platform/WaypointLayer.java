package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.pneumono.client.shaders.Shaders;
import dev.pneumono.client.waypoint.WaypointDrawing;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Where the waypoints come into the picture. What shows through walls goes to the step that the game has for its own shapes on top of
 * everything, which comes after water and also works with "Improved transparency".
 */
public final class WaypointLayer {
	/** Made the first time that there is a waypoint. */
	private static final class OnTop {
		private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
				.withLocation("pipeline/pneumono_waypoint_sides").withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
				.withVertexShader("core/position_color").withFragmentShader("core/position_color").withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
				.withPrimitiveTopology(PrimitiveTopology.QUADS).withCull(false).withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
				.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false)).build();
		static final RenderType SIDES = RenderType.create("pneumono_waypoint_sides", RenderSetup.nonOitBuilder(PIPELINE).createRenderSetup());

		static {
			Shaders.drawsShapes(PIPELINE);
		}
	}

	private static final SubmitNodeCollector.CustomGeometryRenderer SIDES = (pose, out) -> WaypointDrawing.sides(pose, out), EDGES = (pose, out) -> WaypointDrawing.edges(pose, out);
	private static boolean onTop;

	private WaypointLayer() {}

	public static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			onTop = false;
			if (!WaypointDrawing.prepare()) return;
			SubmitNodeCollector collector = context.submitNodeCollector();
			if (!WaypointDrawing.throughWalls()) {
				collector.submitCustomGeometry(context.poseStack(), RenderTypes.debugFilledBox(), SIDES);
				collector.submitCustomGeometry(context.poseStack(), RenderTypes.linesTranslucent(), EDGES);
			} else if (collector.order(0) instanceof SubmitNodeCollection all) {
				onTop = true;
				all.alwaysOnTopGizmos.submit(new CustomFeatureRenderer.Submit(context.poseStack().last().copy(), OnTop.SIDES, SIDES));
				all.alwaysOnTopGizmos.submit(new CustomFeatureRenderer.Submit(context.poseStack().last().copy(), HiddenEdges.LINES, EDGES));
			}
		});
	}

	/** Whether this frame needs the step on top of everything. */
	public static boolean onTop() {
		return onTop;
	}
}
