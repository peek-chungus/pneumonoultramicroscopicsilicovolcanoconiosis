package dev.pneumono.test;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Draws frames without waiting for the game's own. Done differently in each Minecraft version. */
public final class Frames {
	/** Whether the world has not been drawn in this frame yet. Only counted next to VulkanMod. */
	public static boolean isNew;

	private Frames() {}

	static void draw(Minecraft minecraft) {
		minecraft.gameRenderer.render(minecraft.getDeltaTracker(), true);
	}

	/** Draws a frame with the game's debug shapes in it, such as hitboxes, which are only collected in real frames. */
	static void drawWithShapes(Minecraft minecraft) {
		try (var shapes = minecraft.levelRenderer.collectPerFrameGizmos()) {
			draw(minecraft);
		}
	}

	static Camera eyes(Minecraft minecraft) {
		return minecraft.gameRenderer.getMainCamera();
	}

	/** What the last frame showed, if nothing changed the usual field of view. */
	static Frustum view(Minecraft minecraft) {
		Vec3 place = eyes(minecraft).position();
		Matrix4f turn = new Matrix4f().rotation(eyes(minecraft).rotation().conjugate(new Quaternionf()));
		Frustum view = new Frustum(turn, minecraft.gameRenderer.getProjectionMatrix(minecraft.options.fov().get()));
		view.prepare(place.x, place.y, place.z);
		return view;
	}

	/** Whether the game would draw it. */
	static boolean sees(Minecraft minecraft, Entity thing, Frustum view) {
		return minecraft.getEntityRenderDispatcher().shouldRender(thing, view, view.getCamX(), view.getCamY(), view.getCamZ());
	}

	/** What was drawn last. It arrives a few frames later. */
	static void picture(Minecraft minecraft, Consumer<NativeImage> use) {
		Screenshot.takeScreenshot(minecraft.getMainRenderTarget(), use);
	}

	/** Adds a picture to the HUD for good. It is only there while the supplier names one. */
	static void onHud(Identifier id, Supplier<Identifier> picture) {
		HudElementRegistry.addLast(id, (graphics, delta) -> {
			if (picture.get() != null) graphics.blit(RenderPipelines.GUI_TEXTURED, picture.get(), 40, 40, 0, 0, 32, 32, 32, 32);
		});
	}

	/** Makes a new empty picture. If there is one with this name already, it is gone. */
	static void makePicture(Minecraft minecraft, Identifier name) {
		minecraft.getTextureManager().register(name, new DynamicTexture(() -> "a picture", new NativeImage(32, 32, true)));
	}

	static void removePicture(Minecraft minecraft, Identifier name) {
		minecraft.getTextureManager().release(name);
	}

	static RenderTarget target(Minecraft minecraft) {
		return minecraft.getMainRenderTarget();
	}
}
