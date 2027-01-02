package dev.pneumono.client.platform;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.pneumono.client.shaders.Shaders;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.LineRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

/** The game's lines, but nothing in front of them hides them. Made the first time that someone wants them. */
public final class HiddenEdges {
	private static final RenderPipeline PIPELINE = RenderPipelines.lines(new RenderPipelines.LinesParameters(new LineRenderPipelineVariant("pneumono_hidden_edges",
			new ColorTargetState(BlendFunction.TRANSLUCENT), new DepthStencilState(CompareOp.ALWAYS_PASS, false), false), null));
	public static final RenderType LINES = RenderType.create("pneumono_hidden_edges", RenderSetup.nonOitBuilder(PIPELINE)
			.setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());

	static {
		Shaders.drawsLines(PIPELINE);
	}

	private HiddenEdges() {}
}
