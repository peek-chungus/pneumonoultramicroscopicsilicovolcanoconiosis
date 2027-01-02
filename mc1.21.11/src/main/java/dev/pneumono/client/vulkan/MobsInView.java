package dev.pneumono.client.vulkan;

import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.SectionGrid;
import net.vulkanmod.render.chunk.WorldRenderer;

/**
 * Which mobs, players and items you can see, with VulkanMod. It cuts the world into parts of 16 blocks and only asked whether its search for
 * what is in view came to the part with the middle of the mob. So it drew everything close to you, also behind your back. And a mob
 * at the edge of a hidden part was missing, even if most of it was in plain view.
 */
public final class MobsInView {
	/** A thing that touches more parts than this is not worth the search. */
	private static final int MANY = 64;

	private MobsInView() {}

	/** Without VulkanMod's own option for this, it does what the game does. */
	public static boolean on() {
		return Initializer.CONFIG.entityCulling && !PneumonoClient.BASELINE;
	}

	/** Whether to draw something in that box. The game itself only looks at the view. */
	public static boolean test(Frustum view, AABB box, Entity thing) {
		if (!view.isVisible(box)) return false;
		// Names and glowing outlines show through walls.
		return reached(box) || thing.shouldShowName() || Minecraft.getInstance().shouldEntityAppearGlowing(thing);
	}

	/** Whether the search came to any part of the world that the box touches. */
	private static boolean reached(AABB box) {
		WorldRenderer world = WorldRenderer.getInstance();
		SectionGrid parts = world.getSectionGrid();
		short search = world.getLastFrame();
		int fromX = SectionPos.posToSectionCoord(box.minX), toX = SectionPos.posToSectionCoord(box.maxX);
		int fromY = SectionPos.posToSectionCoord(box.minY), toY = SectionPos.posToSectionCoord(box.maxY);
		int fromZ = SectionPos.posToSectionCoord(box.minZ), toZ = SectionPos.posToSectionCoord(box.maxZ);
		if ((toX - fromX + 1L) * (toY - fromY + 1L) * (toZ - fromZ + 1L) > MANY) return true;
		for (int y = fromY; y <= toY; y++) {
			for (int z = fromZ; z <= toZ; z++) {
				for (int x = fromX; x <= toX; x++) {
					RenderSection part = parts.getSectionAtBlockPos(x << 4, y << 4, z << 4);
					// Above and below the world there are no parts.
					if (part == null || part.getLastFrame() == search) return true;
				}
			}
		}
		return false;
	}
}
