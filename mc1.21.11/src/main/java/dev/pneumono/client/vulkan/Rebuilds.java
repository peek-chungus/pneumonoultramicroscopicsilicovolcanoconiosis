package dev.pneumono.client.vulkan;

import net.vulkanmod.render.chunk.RenderSection;

/**
 * Parts of the world that need new faces. VulkanMod only marks such a part, and then searches the whole world for what is in view, where
 * it comes across the marked ones. With a far view that takes longer than all the rest of a frame, and while land or light arrives it
 * happened in every frame. The parts that the last search came across are remembered here instead, so they get their new faces without
 * another search. One that it did not come across can't be seen, and is found once it can. Render thread only.
 */
public interface Rebuilds {
	/** This part of the world was marked. */
	void pneumono$marked(RenderSection section);

	/** In a frame without a search: starts with those that wait. */
	void pneumono$withoutSearch();

	/** Whether some still wait, or land that came into view does. */
	boolean pneumono$waiting();

	/**
	 * Land got its first faces, so a search could find more behind it. While new land comes into view that is so in nearly every frame, and
	 * at a high frame rate most of these searches find next to nothing.
	 */
	void pneumono$newLand();

	/** Whether it is time to look for more behind new land. Then at least four times as long as the last search took has passed since that. */
	boolean pneumono$lookBehind();

	/** Whether the last search came across this part of the world. */
	boolean pneumono$found(RenderSection section);

	/** The search of the world that is loaded, or null. */
	interface Has {
		Rebuilds pneumono$rebuilds();
	}
}
