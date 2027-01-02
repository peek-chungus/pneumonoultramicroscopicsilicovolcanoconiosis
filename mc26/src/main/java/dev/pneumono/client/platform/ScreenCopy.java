package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.pneumono.client.shots.PictureCopy;
import org.lwjgl.system.MemoryUtil;

/** Copies the game's picture the way {@link net.minecraft.client.Screenshot} does. */
public final class ScreenCopy implements PictureCopy {
	private final int width, height;
	private final GpuBuffer buffer;
	private GpuBufferSlice.MappedView view;
	private boolean done;

	/** Null if this kind of picture has to be read by the game. */
	public static PictureCopy of(RenderTarget target) {
		GpuTexture picture = target.getColorTexture();
		if (picture == null || picture.getFormat().blockSize() != 4) return null;
		return new ScreenCopy(picture);
	}

	private ScreenCopy(GpuTexture picture) {
		width = picture.getWidth(0);
		height = picture.getHeight(0);
		buffer = RenderSystem.getDevice().createBuffer(() -> "Screenshot buffer", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, 4L * width * height);
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		encoder.copyTextureToBuffer(picture, buffer, 0, 0);
		RenderSystem.queueFencedTask(() -> done = true);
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
		view = buffer.map(true, false);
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
