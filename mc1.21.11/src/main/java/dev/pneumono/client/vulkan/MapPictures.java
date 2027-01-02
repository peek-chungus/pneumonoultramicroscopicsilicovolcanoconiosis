package dev.pneumono.client.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.textures.GpuTexture;
import net.vulkanmod.render.engine.VkGpuBuffer;
import net.vulkanmod.render.engine.VkGpuTexture;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.render.texture.SpriteUpdateUtil;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkBufferMemoryBarrier;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkMemoryBarrier;

import java.nio.ByteBuffer;

/**
 * What Xaero's World Map asks OpenGL for by itself, done with Vulkan. Without this its map stays black next to VulkanMod.
 * <p>
 * The map keeps each color as alpha, red, green, blue, and saves its pictures to the disk like that. OpenGL can take them in that
 * order and Vulkan can't, so every color is turned by one place on its way in, and back on its way out.
 */
public final class MapPictures {
	private static final int TO_VULKAN = 24, FROM_VULKAN = 8;
	/** One picture of the map: 64 times 64 colors. */
	private static final ByteBuffer READ = MemoryUtil.memAlloc(64 * 64 * 4);

	private MapPictures() {}

	private static VulkanImage image(GpuTexture texture) {
		return ((VkGpuTexture) texture).getVulkanImage();
	}

	private static void turn(long from, long to, int bytes, int bits) {
		for (int i = 0; i < bytes; i += 4) MemoryUtil.memPutInt(to + i, Integer.rotateLeft(MemoryUtil.memGetInt(from + i), bits));
	}

	/** Puts colors of the map where the graphics card can get them. */
	public static void fill(GpuBufferSlice to, ByteBuffer colors) {
		turn(MemoryUtil.memAddress(colors), ((VkGpuBuffer) to.buffer()).getBuffer().getDataPtr() + to.offset(), colors.remaining(), TO_VULKAN);
	}

	/** Colors that came back from the graphics card, in the map's order. They are only there until the next call. */
	public static ByteBuffer read(ByteBuffer colors) {
		int bytes = colors.remaining();
		if (bytes > READ.capacity()) throw new IllegalArgumentException("A picture of the map has " + bytes + " bytes");
		ByteBuffer to = READ.clear().limit(bytes);
		long at = MemoryUtil.memAddress(to);
		// In one go, because single colors are slow to read from there
		MemoryUtil.memCopy(MemoryUtil.memAddress(colors), at, bytes);
		turn(at, at, bytes, FROM_VULKAN);
		return to;
	}

	public static void upload(GpuBuffer from, long offset, GpuTexture to, int level, int x, int y, int width, int height) {
		VulkanImage image = image(to);
		VkCommandBuffer list = ImageUploadHelper.INSTANCE.getOrStartCommandBuffer().getHandle();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			image.transitionImageLayout(stack, list, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
			ImageUtil.copyBufferToImageCmd(stack, list, ((VkGpuBuffer) from).getBuffer().getId(), image.getId(), 0, level, width, height, x, y, (int) offset, width, height);
			ImageUtil.imageTransferMemoryBarrier(stack, list, image, level);
		}
		SpriteUpdateUtil.addTransitionedLayout(image);
	}

	public static void upload(ByteBuffer colors, GpuTexture to, int width, int height) {
		ByteBuffer turned = MemoryUtil.memAlloc(width * height * 4);
		try {
			turn(MemoryUtil.memAddress(colors), MemoryUtil.memAddress(turned), width * height * 4, TO_VULKAN);
			VTextureSelector.setActiveTexture(0);
			VTextureSelector.bindTexture(image(to));
			VTextureSelector.uploadSubTexture(0, 0, width, height, 0, 0, 0, 0, width, MemoryUtil.memAddress(turned));
		} finally {
			MemoryUtil.memFree(turned);
		}
	}

	/** Copies a picture as it is at this point of the frame. {@link BufferMemory} knows when the graphics card has done it. */
	public static void copy(GpuTexture from, GpuBuffer to, long offset) {
		VulkanImage image = image(from);
		long buffer = ((VkGpuBuffer) to).getBuffer().getId();
		Renderer.getInstance().endRenderPass();
		VkCommandBuffer list = Renderer.getCommandBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			image.transitionImageLayout(stack, list, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
			ImageUtil.copyImageToBufferCmd(stack, list, buffer, image.getId(), 0, image.width, image.height, 0, 0, offset, 0, 0);
			image.transitionImageLayout(stack, list, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
			VkBufferMemoryBarrier.Buffer visible = VkBufferMemoryBarrier.calloc(1, stack).sType$Default()
					.srcAccessMask(VK10.VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK10.VK_ACCESS_HOST_READ_BIT)
					.srcQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED)
					.buffer(buffer).size(VK10.VK_WHOLE_SIZE);
			VK10.vkCmdPipelineBarrier(list, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_PIPELINE_STAGE_HOST_BIT, 0, null, visible, null);
		}
		((BufferMemory.Access) to).pneumono$copiedTo();
	}

	/** Reads a finished picture right away, for the export to a file. */
	public static void download(GpuTexture from, ByteBuffer to) {
		VulkanImage image = image(from);
		if (Renderer.isRecording()) Renderer.getInstance().flushCmds();
		long at = MemoryUtil.memAddress(to);
		ImageUtil.downloadTexture(image, at);
		for (int i = 0; i < image.width * image.height * 4; i += 4) {
			int color = MemoryUtil.memGetInt(at + i);
			MemoryUtil.memPutInt(at + i, color & 0xFF00FF00 | color >>> 16 & 0xFF | (color & 0xFF) << 16);
		}
	}

	/** Makes the smaller versions of a picture that are used when it is seen from far away. */
	public static void makeSmaller(GpuTexture texture) {
		VulkanImage image = image(texture);
		if (image.mipLevels < 2 || !Renderer.isRecording()) return;
		Renderer.getInstance().endRenderPass();
		VkCommandBuffer list = Renderer.getCommandBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			int both = VK10.VK_ACCESS_TRANSFER_READ_BIT | VK10.VK_ACCESS_TRANSFER_WRITE_BIT;
			image.transitionImageLayout(stack, list, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
			VulkanImage.transitionLayout(stack, list, image, image.getCurrentLayout(), VK10.VK_IMAGE_LAYOUT_GENERAL, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, both, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, both);
			VkMemoryBarrier.Buffer afterLast = VkMemoryBarrier.calloc(1, stack).sType$Default().srcAccessMask(VK10.VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(both);
			for (int level = 1; level < image.mipLevels; level++) {
				VkImageBlit.Buffer blit = VkImageBlit.calloc(1, stack);
				blit.srcSubresource().aspectMask(image.aspect).mipLevel(level - 1).layerCount(1);
				blit.srcOffsets(1).set(Math.max(image.width >> level - 1, 1), Math.max(image.height >> level - 1, 1), 1);
				blit.dstSubresource().aspectMask(image.aspect).mipLevel(level).layerCount(1);
				blit.dstOffsets(1).set(Math.max(image.width >> level, 1), Math.max(image.height >> level, 1), 1);
				VK10.vkCmdBlitImage(list, image.getId(), VK10.VK_IMAGE_LAYOUT_GENERAL, image.getId(), VK10.VK_IMAGE_LAYOUT_GENERAL, blit, VK10.VK_FILTER_LINEAR);
				VK10.vkCmdPipelineBarrier(list, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, 0, afterLast, null, null);
			}
			VulkanImage.transitionLayout(stack, list, image, VK10.VK_IMAGE_LAYOUT_GENERAL, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, both,
					VK10.VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK10.VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VK10.VK_ACCESS_SHADER_READ_BIT);
		}
	}

	/** Changes the texture between two draws, and keeps how the one before was read. */
	public static void bind(GpuTexture texture) {
		VulkanImage last = VTextureSelector.getBoundTexture(0), next = image(texture);
		if (last != null) next.setSampler(last.getSampler());
		VTextureSelector.bindTexture(0, next);
	}
}
