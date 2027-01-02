package dev.pneumono.client.vulkan;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.QuadTiles;
import net.minecraft.util.Util;
import net.vulkanmod.render.VBO;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.memory.buffer.IndexBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * VulkanMod makes all clouds again whenever the player or the wind has moved by one cloud, which is 12 blocks. That stops the
 * picture for a few milliseconds, every few seconds while walking. This makes them on another thread, and with a few extra around
 * the edge, so that they stay right for a while after the player has moved on.
 * <p>
 * It also gives all of them to the graphics card in every frame, twice, though most are behind the camera or beside the view. Looking
 * at the sky, that is nearly everything the card has to do. So this draws only the ones in view.
 */
public final class VulkanClouds {
	/** Counted in clouds. The ones on screen are good for a camera up to this far from where they were made for. */
	public static final int MARGIN = 8;
	/** Nobody walks or flies this far in the time it takes to make new ones. */
	public static final int WARP = 4 * MARGIN;
	/** Blocks along each side of the tiles that are drawn or left out, which is 16 clouds. */
	private static final int TILE = 192;
	/**
	 * Faces drawn in one go. VulkanMod has one list of which corners belong together, for blocks, menus and clouds. Up to here its
	 * numbers take two bytes. A longer one takes four, and then the card reads twice as much for everything it draws.
	 */
	private static final int AT_ONCE = 65536 / 4;

	/** Clouds for the graphics card, and in which order they are. There is no mesh if no clouds are in sight. */
	public record Made(MeshData mesh, QuadTiles tiles) {
		public static Made of(MeshData mesh) {
			return new Made(mesh, mesh == null ? null : QuadTiles.sort(mesh.vertexBuffer(), mesh.drawState().format().getVertexSize(), TILE));
		}
	}

	/** Only one thread uses this at a time: first the one that makes the clouds, then the render thread, until it has sent them off. */
	private final Tesselator memory = new Tesselator();
	private CompletableFuture<Made> work;
	private boolean wanted;
	private int x;
	private int z;
	private static int used;
	private static int drawn;

	public static int distance(int x, int z, int otherX, int otherZ) {
		return Math.max(Math.abs(x - otherX), Math.abs(z - otherZ));
	}

	/** Does nothing while the last ones are still being made. */
	public void start(int x, int z, Function<Tesselator, MeshData> maker) {
		if (work != null) return;
		this.x = x;
		this.z = z;
		wanted = true;
		// The other threads of the game may all be busy with a new world for a while
		work = CompletableFuture.supplyAsync(() -> Made.of(maker.apply(memory)), Util.ioPool());
	}

	/** Whether new clouds are done that are good for a camera here. */
	public boolean readyFor(int cameraX, int cameraZ) {
		if (work == null || !work.isDone()) return false;
		if (wanted && !work.isCompletedExceptionally() && distance(x, z, cameraX, cameraZ) <= MARGIN) return true;
		if (work.isCompletedExceptionally()) PneumonoClient.LOGGER.warn("Could not make clouds in the background", work.exceptionNow());
		else if (work.join().mesh != null) work.join().mesh.close();
		work = null;
		return false;
	}

	public int x() {
		return x;
	}

	public int z() {
		return z;
	}

	/** Hands them over. */
	public Made take() {
		Made clouds = work.join();
		work = null;
		used++;
		return clouds;
	}

	/** For tests: how often clouds from the background came on screen. */
	public static int used() {
		return used;
	}

	/** Something else has changed, so the ones that are being made are no use. */
	public void drop() {
		wanted = false;
	}

	/** Finds the ones in view, for a camera that VulkanMod knows already. Returns how many groups there are to {@link #draw}. */
	public static int find(QuadTiles tiles) {
		// Beryl can draw the world from other places than the camera, such as the sun
		boolean all = !Modules.FAST_DRAWING.on() || VulkanPipelines.BERYL;
		int groups = all ? tiles.takeAll() : tiles.look(VRenderSystem.MVP.buffer);
		drawn = 0;
		for (int group = 0; group < groups; group++) drawn += tiles.to(group) - tiles.from(group);
		return groups;
	}

	/** Draws them, with the pipeline that is set. */
	public static void draw(VBO clouds, QuadTiles tiles, int groups) {
		VkCommandBuffer commands = Renderer.getCommandBuffer();
		IndexBuffer list = Renderer.getDrawer().getQuadsIndexBuffer().getIndexBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VK10.vkCmdBindVertexBuffers(commands, 0, stack.longs(clouds.getVertexBuffer().getId()), stack.longs(clouds.getVertexBuffer().getOffset()));
		}
		Renderer.getDrawer().bindIndexBuffer(commands, list, list.indexType.value);
		for (int group = 0; group < groups; group++) {
			for (int face = tiles.from(group); face < tiles.to(group); face += AT_ONCE) {
				VK10.vkCmdDrawIndexed(commands, Math.min(AT_ONCE, tiles.to(group) - face) * 6, 1, 0, face * 4, 0);
			}
		}
	}

	/** For tests: how many faces the last frame drew, or tried to. */
	public static int drawn() {
		return drawn;
	}
}
