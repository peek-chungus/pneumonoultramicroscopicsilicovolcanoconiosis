package dev.pneumono.client.platform;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.gui.render.TextureSetup;
import org.lwjgl.system.MemoryUtil;

/** A picture on the graphics card that the client makes itself. Between its dots, the colors blend. */
public final class PaintPage {
	public static final int SIDE = 1024;

	private final GpuTexture texture;
	private final GpuTextureView view;

	public PaintPage(String name, int width, int height) {
		texture = RenderSystem.getDevice().createTexture(name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, width, height, 1, 1);
		view = RenderSystem.getDevice().createTextureView(texture);
	}

	/** Replaces a part of the picture. The first dot is the top left one, and each is opacity, blue, green and red. */
	public void write(int[] pixels, int x, int y, int width, int height) {
		try (NativeImage image = new NativeImage(width, height, false)) {
			MemoryUtil.memIntBuffer(image.getPointer(), width * height).put(pixels, 0, width * height);
			RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image, 0, 0, x, y, width, height, 0, 0);
		}
	}

	TextureSetup setup() {
		GpuSampler smooth = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		return TextureSetup.singleTexture(view, smooth);
	}

	public void close() {
		view.close();
		texture.close();
	}
}
