package dev.pneumono.client.early;

import dev.pneumono.client.Modules;
import dev.pneumono.client.mixin.BeardifierAccess;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

import java.util.List;

/**
 * Next to villages and other buildings the game adds ground and takes some away, so that they don't hang in the air. For that it goes through all parts of all buildings around for every single block.
 * Most of them are too far away to do anything, though. This knows how far each part reaches, so that only the blocks in there have to be looked at.
 */
public final class Buildings {
	/** The game's list of buildings around a chunk. */
	public interface Keeper {
		Buildings pneumono$buildings();
	}

	/** The blocks that a part may change. */
	public record Area(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		private boolean meets(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
			return this.maxX >= minX && this.minX <= maxX && this.maxZ >= minZ && this.minZ <= maxZ && this.maxY >= minY && this.minY <= maxY;
		}
	}

	/** No part changes a block that is this far away. */
	private static final int TOO_FAR = 12;

	/** The parts, and the places where two of them meet. */
	public final List<Beardifier.Rigid> parts;
	public final List<JigsawJunction> joints;
	private final Area[] areas;

	public Buildings(BeardifierAccess game) {
		parts = game.pneumono$parts();
		joints = game.pneumono$joints();
		areas = new Area[parts.size() + joints.size()];
		for (int n = 0; n < areas.length; n++) {
			Area area = n < parts.size() ? around(parts.get(n)) : around(joints.get(n - parts.size()));
			BoundingBox all = game.pneumono$around();
			areas[n] = new Area(Math.max(area.minX, all.minX()), Math.max(area.minY, all.minY()), Math.max(area.minZ, all.minZ()), Math.min(area.maxX, all.maxX()), Math.min(area.maxY, all.maxY()), Math.min(area.maxZ, all.maxZ()));
		}
	}

	public static boolean on() {
		return Modules.FAST_WORLD_LOAD.on() && OnlyTheGame.MAKES_LAND;
	}

	private static Area around(Beardifier.Rigid part) {
		BoundingBox box = part.box();
		int ground = ground(part);
		return switch (part.terrainAdjustment()) {
			case NONE, ENCAPSULATE -> around(box, box.minY(), box.maxY());
			case BURY, BEARD_THIN -> around(box, ground, ground);
			case BEARD_BOX -> around(box, ground, box.maxY());
		};
	}

	private static Area around(BoundingBox box, int bottom, int top) {
		return new Area(box.minX() - TOO_FAR, bottom - TOO_FAR, box.minZ() - TOO_FAR, box.maxX() + TOO_FAR, top + TOO_FAR, box.maxZ() + TOO_FAR);
	}

	private static Area around(JigsawJunction joint) {
		int x = joint.getSourceX(), y = joint.getSourceGroundY(), z = joint.getSourceZ();
		return new Area(x - TOO_FAR, y - TOO_FAR, z - TOO_FAR, x + TOO_FAR, y + TOO_FAR, z + TOO_FAR);
	}

	/** The height of the ground that a part stands on. */
	public static int ground(Beardifier.Rigid part) {
		return part.box().minY() + part.groundLevelDelta();
	}

	/** The parts come first, and then the joints. */
	public Area area(int number) {
		return areas[number];
	}

	/** Whether any building may change one of these blocks. */
	public boolean reach(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		for (Area area : areas) if (area.meets(minX, minY, minZ, maxX, maxY, maxZ)) return true;
		return false;
	}
}
