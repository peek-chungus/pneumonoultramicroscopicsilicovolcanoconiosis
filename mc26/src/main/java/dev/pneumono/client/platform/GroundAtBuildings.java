package dev.pneumono.client.platform;

import dev.pneumono.client.early.Buildings;
import dev.pneumono.client.mixin.BeardifierAccess;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

/** Works out how much ground the {@link Buildings} around a chunk add and take away. */
public final class GroundAtBuildings {
	private static final int SIZE = 24, HALF = SIZE / 2;
	/** What a part does to a block at any distance, if that depends on nothing else. The numbers for one column are next to each other. */
	private static final float[] CARRY = new float[SIZE * SIZE * SIZE];

	static {
		for (int n = 0; n < CARRY.length; n++) CARRY[n] = BeardifierAccess.pneumono$carry(n / SIZE / SIZE - HALF, n % SIZE - HALF, n / SIZE % SIZE - HALF, n % SIZE - HALF);
	}

	private GroundAtBuildings() {}

	private static int column(int x, int z) {
		return ((x + HALF) * SIZE + z + HALF) * SIZE + HALF;
	}

	/** Fills in the numbers for these blocks. For each of them the parts come in the same order as in the game, because the last digit of a sum depends on it. */
	public static void add(Buildings buildings, DensityBuffer numbers, DensityVolume blocks) {
		numbers.fill(0);
		int parts = buildings.parts.size();
		for (int n = 0; n < parts + buildings.joints.size(); n++) {
			Buildings.Area area = buildings.area(n);
			int left = Math.max(area.minX(), blocks.minBlockX()), right = Math.min(area.maxX(), blocks.maxBlockX());
			int front = Math.max(area.minZ(), blocks.minBlockZ()), back = Math.min(area.maxZ(), blocks.maxBlockZ());
			int bottom = Math.max(area.minY(), blocks.minBlockY()), top = Math.min(area.maxY(), blocks.maxBlockY());
			if (bottom > top) continue;
			for (int x = left; x <= right; x++) {
				for (int z = front; z <= back; z++) {
					int index = blocks.indexUnchecked(x - blocks.minBlockX(), bottom - blocks.minBlockY(), z - blocks.minBlockZ());
					if (n < parts) part(buildings.parts.get(n), numbers, index, x, z, bottom, top);
					else joint(buildings.joints.get(n - parts), numbers, index, x, z, bottom, top);
				}
			}
		}
	}

	private static void part(Beardifier.Rigid part, DensityBuffer numbers, int index, int x, int z, int bottom, int top) {
		BoundingBox box = part.box();
		TerrainAdjustment kind = part.terrainAdjustment();
		int ground = Buildings.ground(part), offX = Math.max(0, Math.max(box.minX() - x, x - box.maxX())), offZ = Math.max(0, Math.max(box.minZ() - z, z - box.maxZ()));
		if (kind == TerrainAdjustment.BEARD_THIN) {
			carry(numbers, index, offX, offZ, bottom - ground, top - ground, 0.8F);
			return;
		}
		for (int y = bottom; y <= top; y++) {
			numbers.addTo(index++, switch (kind) {
				case NONE, BEARD_THIN -> 0;
				case BURY -> BeardifierAccess.pneumono$bury(offX, (y - ground) / 2F, offZ);
				case BEARD_BOX -> BeardifierAccess.pneumono$carry(offX, Math.max(0, Math.max(ground - y, y - box.maxY())), offZ, y - ground) * 0.8F;
				case ENCAPSULATE -> BeardifierAccess.pneumono$bury(offX / 2F, Math.max(0, Math.max(box.minY() - y, y - box.maxY())) / 2F, offZ / 2F) * 0.8F;
			});
		}
	}

	private static void joint(JigsawJunction joint, DensityBuffer numbers, int index, int x, int z, int bottom, int top) {
		carry(numbers, index, x - joint.getSourceX(), z - joint.getSourceZ(), bottom - joint.getSourceGroundY(), top - joint.getSourceGroundY(), 0.4F);
	}

	private static void carry(DensityBuffer numbers, int index, int offX, int offZ, int from, int to, float times) {
		if (offX >= HALF || offZ >= HALF) return;
		int column = column(offX, offZ);
		for (int y = from; y <= Math.min(to, HALF - 1); y++) numbers.addTo(index++, CARRY[column + y] * times);
	}
}
