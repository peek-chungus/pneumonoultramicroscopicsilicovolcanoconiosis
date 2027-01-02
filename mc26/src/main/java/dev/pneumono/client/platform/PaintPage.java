package dev.pneumono.client.platform;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.TextureResources;
import org.lwjgl.system.MemoryUtil;

/** A picture on the graphics card that the client makes itself. Between its dots, the colors blend. */
public final class PaintPage {
	public static final int SIDE = 1024;

	private final TextureResources resources;

	public PaintPage(String name, int width, int height) {
		try (NativeImage empty = new NativeImage(width, height, true)) {
			resources = TextureResources.from2dImage(() -> name, empty, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
		}
	}

	/** Replaces a part of the picture. The first dot is the top left one, and each is opacity, blue, green and red. */
	public void write(int[] pixels, int x, int y, int width, int height) {
		try (NativeImage image = new NativeImage(width, height, false)) {
			MemoryUtil.memIntBuffer(image.getPointer(), width * height).put(pixels, 0, width * height);
			image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.texture(), 0, 0, x, y);
		}
	}

	TextureSetup setup() {
		return TextureSetup.singleTexture(resources.textureView(), resources.sampler());
	}

	public void close() {
		resources.close();
	}
}
