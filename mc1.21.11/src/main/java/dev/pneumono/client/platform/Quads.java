package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;

/** Many rectangles with parts of one picture on them, which the graphics card gets all at once. They must not change any more. */
public final class Quads {
	private final PaintPage page;
	/** For each one: left, top, right, bottom, and the same four within the picture, from 0 to 1. */
	private final float[] places;
	/** For each one: at the top and at the bottom. */
	private final int[] colors;

	public Quads(PaintPage page, float[] places, int[] colors) {
		this.page = page;
		this.places = places;
		this.colors = colors;
	}

	/** What the game keeps until it draws the frame. */
	GuiElementRenderState at(Matrix3x2f pose, ScreenRectangle clip) {
		float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
		for (int i = 0; i < places.length; i += 8) {
			left = Math.min(left, places[i]);
			top = Math.min(top, places[i + 1]);
			right = Math.max(right, places[i + 2]);
			bottom = Math.max(bottom, places[i + 3]);
		}
		int x = (int) Math.floor(left), y = (int) Math.floor(top);
		ScreenRectangle all = new ScreenRectangle(x, y, (int) Math.ceil(right) - x, (int) Math.ceil(bottom) - y).transformMaxBounds(pose);
		return new Element(this, pose, page.setup(), clip, clip == null ? all : clip.intersection(all));
	}

	private record Element(Quads quads, Matrix3x2f pose, TextureSetup textureSetup, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		public void buildVertices(VertexConsumer out) {
			float[] p = quads.places;
			int[] c = quads.colors;
			for (int i = 0, color = 0; i < p.length; i += 8, color += 2) {
				out.addVertexWith2DPose(pose, p[i], p[i + 1]).setUv(p[i + 4], p[i + 5]).setColor(c[color]);
				out.addVertexWith2DPose(pose, p[i], p[i + 3]).setUv(p[i + 4], p[i + 7]).setColor(c[color + 1]);
				out.addVertexWith2DPose(pose, p[i + 2], p[i + 3]).setUv(p[i + 6], p[i + 7]).setColor(c[color + 1]);
				out.addVertexWith2DPose(pose, p[i + 2], p[i + 1]).setUv(p[i + 6], p[i + 5]).setColor(c[color]);
			}
		}
	}
}
