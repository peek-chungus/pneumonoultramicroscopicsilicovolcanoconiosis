package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.pneumono.client.shots.PictureCopy;
import dev.pneumono.client.vulkan.KnownVersionOnly;
import dev.pneumono.client.vulkan.VulkanScreenCopy;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.system.MemoryUtil;

/** Copies the game's picture the way {@link net.minecraft.client.Screenshot} does. */
public final class ScreenCopy implements PictureCopy {
	private final int width, height;
	private final GpuBuffer buffer;
	private GpuBuffer.MappedView view;
	private boolean done;

	/** Null if this kind of picture has to be read by the game. */
	public static PictureCopy of(RenderTarget target) {
		GpuTexture picture = target.getColorTexture();
		if (picture == null || picture.getFormat().pixelSize() != 4) return null;
		if (FabricLoader.getInstance().isModLoaded("vulkanmod")) return KnownVersionOnly.MATCHES ? VulkanScreenCopy.of(picture) : null;
		return new ScreenCopy(picture);
	}

	private ScreenCopy(GpuTexture picture) {
		width = picture.getWidth(0);
		height = picture.getHeight(0);
		buffer = RenderSystem.getDevice().createBuffer(() -> "Screenshot buffer", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, 4L * width * height);
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		encoder.copyTextureToBuffer(picture, buffer, 0, () -> done = true, 0);
	}

	@Override
	public int width() {
		return width;
	}

	@Override
	public int height() {
		return height;
	}

	@Override
	public boolean done() {
		return done;
	}

	@Override
	public boolean finish() {
		return done;
	}

	@Override
	public long open() {
		view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false);
		return MemoryUtil.memAddress(view.data());
	}

	@Override
	public boolean fromTop() {
		return false;
	}

	@Override
	public boolean blueFirst() {
		return false;
	}

	@Override
	public void close() {
		view.close();
		buffer.close();
	}
}
