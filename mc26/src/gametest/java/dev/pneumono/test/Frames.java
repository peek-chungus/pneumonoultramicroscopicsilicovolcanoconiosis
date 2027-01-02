package dev.pneumono.test;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Draws frames without waiting for the game's own. Done differently in each Minecraft version. */
final class Frames {
	private static TextureResources picture;

	private Frames() {}

	static void draw(Minecraft minecraft) {
		DeltaTracker time = minecraft.getDeltaTracker();
		minecraft.gameRenderer.update(time);
		minecraft.gameRenderer.extract(time, true);
		minecraft.gameRenderer.render();
		RenderSystem.getDevice().createCommandEncoder().submit();
	}

	/** Draws a frame with the game's debug shapes in it, such as hitboxes, which are only collected in real frames. */
	static void drawWithShapes(Minecraft minecraft) {
		try (var shapes = minecraft.levelExtractor.collectPerFrameMainThreadGizmos()) {
			draw(minecraft);
		}
	}

	static Camera eyes(Minecraft minecraft) {
		return minecraft.gameRenderer.mainCamera();
	}

	/** What the last frame showed. */
	static Frustum view(Minecraft minecraft) {
		return eyes(minecraft).getCullFrustum();
	}

	/** Whether the game would draw it. */
	static boolean sees(Minecraft minecraft, Entity thing, Frustum view) {
		return minecraft.getEntityRenderDispatcher().shouldRender(thing, view, view.getCamX(), view.getCamY(), view.getCamZ(), 1);
	}

	/** What was drawn last. It arrives a few frames later. */
	static void picture(Minecraft minecraft, Consumer<NativeImage> use) {
		Screenshot.takeScreenshot(minecraft.gameRenderer.mainRenderTarget(), use);
	}

	/** Adds a picture to the HUD for good. It is only there while the supplier names one. */
	static void onHud(Identifier id, Supplier<Identifier> picture) {
		HudElementRegistry.addLast(id, graphics -> {
			if (picture.get() != null) graphics.blit(GuiPipeline.TEXTURED, picture.get(), 40, 40, 0, 0, 32, 32, 32, 32);
		});
	}

	/** Makes a new empty picture. If there is one with this name already, it is gone. */
	static void makePicture(Minecraft minecraft, Identifier name) {
		removePicture(minecraft, name);
		try (NativeImage image = new NativeImage(32, 32, true)) {
			picture = TextureResources.from2dImage(() -> "a picture", image);
		}
		minecraft.getTextureManager().registerProvider(name, new ExternalTextureProvider(picture));
	}

	static void removePicture(Minecraft minecraft, Identifier name) {
		if (picture == null) return;
		minecraft.getTextureManager().release(name);
		picture.close();
		picture = null;
	}

	static RenderTarget target(Minecraft minecraft) {
		return minecraft.gameRenderer.mainRenderTarget();
	}
}
