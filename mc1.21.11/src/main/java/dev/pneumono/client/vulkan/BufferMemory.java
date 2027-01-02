package dev.pneumono.client.vulkan;

import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.buffer.Buffer;

import java.util.ArrayDeque;

/**
 * OpenGL draws everything with what was in a buffer at that moment, even if the buffer is filled again right after. VulkanMod 0.6.8
 * collects a frame's drawing and does it at the end, but fills all buffers before that. So a mod that uses one buffer for several
 * things in a frame drew all of them with the last content. Now a buffer that is filled from the start gets other memory for it.
 */
public final class BufferMemory {
	/** Added to VulkanMod's buffers. */
	public interface Access {
		void pneumono$beforeWrite(long offset, int size);

		/** What is in it is not needed anymore, so the next write starts over, even if it only fills a part. */
		void pneumono$startOver();

		/** The graphics card writes to it in this frame. */
		void pneumono$copiedTo();

		void pneumono$waitForCopy();
	}

	private record Spare(Buffer memory, int lastUsed) {}

	/** Goes up with every frame. */
	private static int frame;

	private final ArrayDeque<Spare> spares = new ArrayDeque<>();

	public static void newFrame() {
		frame++;
	}

	public static int frame() {
		return frame;
	}

	/** Whether the graphics card is done with a frame. VulkanMod waits for it before it starts one more than it allows. */
	public static boolean isDone(int asked) {
		return frame - asked >= Renderer.getFramesNum();
	}

	public static void waitFor(int asked) {
		if (isDone(asked)) return;
		if (asked == frame) Renderer.getInstance().flushCmds();
		else Vulkan.waitIdle();
	}

	/** Puts the memory away until nothing is drawn with it anymore, and gives back other memory of the same size. */
	public Buffer swap(Buffer memory) {
		spares.add(new Spare(memory, frame));
		if (isDone(spares.peek().lastUsed)) {
			Buffer next = spares.poll().memory;
			// Fewer are needed than before
			while (frame - spares.peek().lastUsed > 100) MemoryManager.getInstance().addToFreeable(spares.poll().memory);
			return next;
		}
		Buffer next = new Buffer(memory.name, memory.usage, memory.type);
		next.createBuffer(memory.getBufferSize());
		return next;
	}

	public void free() {
		for (Spare spare : spares) MemoryManager.getInstance().addToFreeable(spare.memory);
		spares.clear();
	}
}
