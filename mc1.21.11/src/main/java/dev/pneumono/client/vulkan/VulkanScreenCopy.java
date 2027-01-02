package dev.pneumono.client.vulkan;

import com.mojang.blaze3d.textures.GpuTexture;
import dev.pneumono.client.shots.PictureCopy;
import net.fabricmc.loader.api.FabricLoader;
import net.vulkanmod.render.engine.VkGpuTexture;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkMemoryBarrier;

/** VulkanMod 0.6.8 waits until the graphics card has copied the picture. This lets the game go on and asks again before each frame. */
public final class VulkanScreenCopy implements PictureCopy {
	private final int width, height;
	private final boolean blueFirst;
	private final Buffer memory;
	private final CommandPool.CommandBuffer commands;

	/** Null for Beryl, which takes its screenshots from another picture. */
	public static PictureCopy of(GpuTexture picture) {
		VulkanImage image = ((VkGpuTexture) picture).getVulkanImage();
		if (image == null || image.formatSize != 4 || FabricLoader.getInstance().isModLoaded("beryl")) return null;
		return new VulkanScreenCopy(image);
	}

	private VulkanScreenCopy(VulkanImage image) {
		width = image.width;
		height = image.height;
		blueFirst = image.format == VK10.VK_FORMAT_B8G8R8A8_UNORM;
		// Does nothing between two frames, where this is called from as long as "Screenshots" is on
		Renderer.getInstance().flushCmds();
		memory = new Buffer("Screenshot", VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT, MemoryTypes.HOST_MEM);
		memory.createBuffer(4L * width * height);
		commands = DeviceManager.getGraphicsQueue().beginCommands();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			int before = image.getCurrentLayout();
			image.transitionImageLayout(stack, commands.getHandle(), VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
			ImageUtil.copyImageToBufferCmd(stack, commands.getHandle(), memory.getId(), image.getId(), 0, width, height, 0, 0, 0, 0, 0);
			image.transitionImageLayout(stack, commands.getHandle(), before);
			// Nobody waits here, so the next frame must not draw over the picture before it is copied
			VkMemoryBarrier.Buffer all = VkMemoryBarrier.calloc(1, stack).sType$Default().srcAccessMask(VK10.VK_ACCESS_MEMORY_WRITE_BIT)
					.dstAccessMask(VK10.VK_ACCESS_MEMORY_READ_BIT | VK10.VK_ACCESS_MEMORY_WRITE_BIT | VK10.VK_ACCESS_HOST_READ_BIT);
			VK10.vkCmdPipelineBarrier(commands.getHandle(), VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT | VK10.VK_PIPELINE_STAGE_HOST_BIT, 0, all, null, null);
		}
		DeviceManager.getGraphicsQueue().submitCommands(commands);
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
		return VK10.vkGetFenceStatus(Vulkan.getVkDevice(), commands.getFence()) != VK10.VK_NOT_READY;
	}

	@Override
	public boolean finish() {
		VK10.vkWaitForFences(Vulkan.getVkDevice(), commands.getFence(), true, -1);
		return true;
	}

	@Override
	public long open() {
		commands.reset();
		return memory.getDataPtr();
	}

	@Override
	public boolean fromTop() {
		return true;
	}

	@Override
	public boolean blueFirst() {
		return blueFirst;
	}

	@Override
	public void close() {
		memory.scheduleFree();
	}
}
