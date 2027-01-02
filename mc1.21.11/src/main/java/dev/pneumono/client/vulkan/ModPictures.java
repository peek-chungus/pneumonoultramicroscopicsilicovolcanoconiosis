package dev.pneumono.client.vulkan;

import com.mojang.blaze3d.textures.GpuTexture;
import dev.pneumono.client.PneumonoClient;
import net.vulkanmod.render.engine.VkGpuTexture;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;

/**
 * Pictures that a mod puts in place of the screen, so that the game draws into them. Xaero's maps and Gnetum do that. VulkanMod 0.6.8
 * took every such picture for the screen, so what belonged into them landed on the screen instead.
 * <p>
 * VulkanMod also keeps pictures the other way up than OpenGL does. It turns the game's own ones around where they are used, but those
 * mods expect them like in OpenGL. So into these pictures it draws from the bottom up, which is what OpenGL does.
 */
public final class ModPictures {
	/** Added to VulkanMod's pictures, and to the states that it makes pipelines for. */
	public interface Rows {
		boolean pneumono$fromBottom();
	}

	public interface Picture extends Rows {
		void pneumono$setFromBottom();
	}

	private ModPictures() {}

	/** The picture that is really on the screen, whatever stands in its place. */
	public static GpuTexture screen(GpuTexture inPlace) {
		if (PneumonoClient.BASELINE) return inPlace;
		GpuTexture screen = Renderer.getInstance().getMainPass().getColorAttachment();
		if (inPlace != screen && inPlace instanceof VkGpuTexture picture && picture.getVulkanImage() instanceof Picture rows) rows.pneumono$setFromBottom();
		return screen;
	}

	public static boolean fromBottom(GpuTexture texture) {
		return texture instanceof VkGpuTexture picture && picture.getVulkanImage() instanceof Rows rows && rows.pneumono$fromBottom();
	}

	/** Whether the picture that is being drawn into right now is one of these. */
	public static boolean drawnFromBottom() {
		Framebuffer bound = Renderer.getInstance().getBoundFramebuffer();
		return bound != null && bound.getColorAttachment() instanceof Rows rows && rows.pneumono$fromBottom();
	}
}
