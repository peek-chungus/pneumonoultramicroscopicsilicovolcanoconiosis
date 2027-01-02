package dev.pneumono.client.platform;

import dev.pneumono.client.early.Buildings;
import dev.pneumono.client.mixin.BeardifierAccess;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

import java.util.Arrays;

/** Works out how much ground the {@link Buildings} around a chunk add and take away. */
public final class GroundAtBuildings {
	private static final int SIZE = 24, HALF = SIZE / 2;
	/** What a part does to a block at any distance, if that depends on nothing else. The numbers for one column are next to each other. */
	private static final double[] CARRY = new double[SIZE * SIZE * SIZE];

	static {
		for (int n = 0; n < CARRY.length; n++) CARRY[n] = BeardifierAccess.pneumono$carry(n / SIZE / SIZE - HALF, n % SIZE - HALF, n / SIZE % SIZE - HALF, n % SIZE - HALF);
	}

	private GroundAtBuildings() {}

	private static int column(int x, int z) {
		return ((x + HALF) * SIZE + z + HALF) * SIZE + HALF;
	}

	/** Fills in the numbers for a box of the game, which starts with the highest blocks. For each block the parts come in the same order as in the game, because the last digit of a sum depends on it. */
	public static void add(Buildings buildings, double[] numbers, int minX, int minY, int minZ, int width, int height) {
		Arrays.fill(numbers, 0);
		int maxX = minX + width - 1, maxY = minY + height - 1, maxZ = minZ + width - 1, parts = buildings.parts.size();
		for (int n = 0; n < parts + buildings.joints.size(); n++) {
			Buildings.Area area = buildings.area(n);
			int left = Math.max(area.minX(), minX), right = Math.min(area.maxX(), maxX);
			int front = Math.max(area.minZ(), minZ), back = Math.min(area.maxZ(), maxZ);
			int bottom = Math.max(area.minY(), minY), top = Math.min(area.maxY(), maxY);
			if (bottom > top) continue;
			for (int x = left; x <= right; x++) {
				for (int z = front; z <= back; z++) {
					int index = ((maxY - bottom) * width + x - minX) * width + z - minZ;
					if (n < parts) part(buildings.parts.get(n), numbers, index, width * width, x, z, bottom, top);
					else joint(buildings.joints.get(n - parts), numbers, index, width * width, x, z, bottom, top);
				}
			}
		}
	}

	private static void part(Beardifier.Rigid part, double[] numbers, int index, int layer, int x, int z, int bottom, int top) {
		BoundingBox box = part.box();
		TerrainAdjustment kind = part.terrainAdjustment();
		int ground = Buildings.ground(part), offX = Math.max(0, Math.max(box.minX() - x, x - box.maxX())), offZ = Math.max(0, Math.max(box.minZ() - z, z - box.maxZ()));
		if (kind == TerrainAdjustment.BEARD_THIN) {
			carry(numbers, index, layer, offX, offZ, bottom - ground, top - ground, 0.8);
			return;
		}
		for (int y = bottom; y <= top; y++) {
			double more = switch (kind) {
				case NONE, BEARD_THIN -> 0;
				case BURY -> BeardifierAccess.pneumono$bury(offX, (y - ground) / 2.0, offZ);
				case BEARD_BOX -> BeardifierAccess.pneumono$carry(offX, Math.max(0, Math.max(ground - y, y - box.maxY())), offZ, y - ground) * 0.8;
				case ENCAPSULATE -> BeardifierAccess.pneumono$bury(offX / 2.0, Math.max(0, Math.max(box.minY() - y, y - box.maxY())) / 2.0, offZ / 2.0) * 0.8;
			};
			numbers[index] += more;
			index -= layer;
		}
	}

	private static void joint(JigsawJunction joint, double[] numbers, int index, int layer, int x, int z, int bottom, int top) {
		carry(numbers, index, layer, x - joint.getSourceX(), z - joint.getSourceZ(), bottom - joint.getSourceGroundY(), top - joint.getSourceGroundY(), 0.4);
	}

	private static void carry(double[] numbers, int index, int layer, int offX, int offZ, int from, int to, double times) {
		if (offX >= HALF || offZ >= HALF) return;
		int column = column(offX, offZ);
		for (int y = from; y <= Math.min(to, HALF - 1); y++, index -= layer) numbers[index] += CARRY[column + y] * times;
	}
}
