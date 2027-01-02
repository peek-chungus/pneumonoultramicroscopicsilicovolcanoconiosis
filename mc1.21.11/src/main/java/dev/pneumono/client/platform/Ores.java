package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.OnlyTheGame;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.AlwaysTrueTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

import java.util.List;
import java.util.Set;

/**
 * Ores, dirt, granite and so on come in clumps. A clump is a row of balls, and the ones in the middle are the thickest. Every chunk gets hundreds of clumps. For each block of each ball, the game looks for the
 * right cube of the right chunk again, and asks its rules what can turn into ore. This does it once for a row of blocks, and once for each kind of block that comes up. It also sees sooner if a clump is
 * somewhere up in the air.
 *
 * <p>The blocks come in the same order as in the game, and so do the random numbers. So the clumps are the same, and everything that grows after them.
 */
public final class Ores {
	private static final boolean AS_ALWAYS = OnlyTheGame.unchanged(OreFeature.class) && OnlyTheGame.unchanged(BulkSectionAccess.class);
	/** These only look at the block. Others also take a random number. */
	private static final Set<Class<?>> PLAIN_RULES = Set.of(TagMatchTest.class, BlockMatchTest.class, BlockStateMatchTest.class, AlwaysTrueTest.class);

	/** The game has no bigger clumps. Here, each row of blocks has to fit into one number. */
	private static final int MOST = 64;

	/** A new chunk remembers how high its land is once. */
	public interface Land {
		/** The height of the highest block of rock before trees and so on, or the highest number of all if that may still change. */
		int pneumono$highest();
	}

	private Ores() {}

	/** Whether this knows how to do it, or the game has to. */
	public static boolean canPlace(OreFeature feature, WorldGenLevel level, OreConfiguration ore) {
		if (!Modules.FAST_WORLD_LOAD.on() || !OnlyTheGame.MAKES_LAND || !AS_ALWAYS || feature.getClass() != OreFeature.class || level.getClass() != WorldGenRegion.class || ore.targetStates.size() > Long.SIZE || ore.size > MOST) return false;
		for (OreConfiguration.TargetBlockState kind : ore.targetStates) if (!PLAIN_RULES.contains(kind.target.getClass())) return false;
		return true;
	}

	/** @return whether there is at least one more block of ore now */
	public static boolean place(WorldGenLevel level, RandomSource random, BlockPos middle, OreConfiguration ore) {
		int size = ore.size;
		float direction = random.nextFloat() * (float) Math.PI, half = size / 8.0F;
		double sideX = Math.sin(direction) * half, sideZ = Math.cos(direction) * half;
		int thick = Mth.ceil((size / 16.0F * 2 + 1) / 2), reach = Mth.ceil(half) + thick;
		double fromY = middle.getY() + random.nextInt(3) - 2, toY = middle.getY() + random.nextInt(3) - 2;
		int left = middle.getX() - reach, bottom = middle.getY() - 2 - thick, front = middle.getZ() - reach, width = 2 * reach, height = 2 * (2 + thick);
		if (!isBelowTheSurface(level, left, bottom, front, width)) return false;

		double[] x = new double[size], y = new double[size], z = new double[size], radius = new double[size];
		for (int n = 0; n < size; n++) {
			float part = (float) n / size;
			x[n] = Mth.lerp(part, middle.getX() + sideX, middle.getX() - sideX);
			y[n] = Mth.lerp(part, fromY, toY);
			z[n] = Mth.lerp(part, middle.getZ() + sideZ, middle.getZ() - sideZ);
			radius[n] = ((Mth.sin((float) Math.PI * part) + 1) * (random.nextDouble() * size / 16) + 1) / 2;
		}
		leaveOutHiddenBalls(x, y, z, radius);

		Clump clump = new Clump(level, random, ore, left, bottom, front, width, height);
		try (clump.cubes) {
			for (int n = 0; n < size; n++) if (radius[n] >= 0) clump.add(x[n], y[n], z[n], radius[n]);
		}
		return clump.placed;
	}

	private static boolean isBelowTheSurface(WorldGenLevel level, int left, int bottom, int front, int width) {
		for (int chunkX = left >> 4; chunkX <= left + width >> 4; chunkX++) {
			for (int chunkZ = front >> 4; chunkZ <= front + width >> 4; chunkZ++) {
				ChunkAccess chunk = level.getChunk(chunkX, chunkZ);
				if (chunk.getClass() == ProtoChunk.class && ((Land) chunk).pneumono$highest() + 1 < bottom) continue;
				int fromX = Math.max(left, chunkX << 4), toX = Math.min(left + width, (chunkX << 4) + 15), fromZ = Math.max(front, chunkZ << 4), toZ = Math.min(front + width, (chunkZ << 4) + 15);
				// This also makes the height map if there is none
				if (chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, fromX & 15, fromZ & 15) + 1 >= bottom) return true;
				// Finished chunks have other height maps
				Heightmap heights = chunk.getClass() == ProtoChunk.class ? chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG) : null;
				for (int x = fromX; x <= toX; x++) {
					for (int z = fromZ; z <= toZ; z++) {
						if ((heights != null ? heights.getFirstAvailable(x & 15, z & 15) : chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x & 15, z & 15) + 1) >= bottom) return true;
					}
				}
			}
		}
		return false;
	}

	/** A ball that is completely inside of another one gets a radius below zero. */
	private static void leaveOutHiddenBalls(double[] x, double[] y, double[] z, double[] radius) {
		// The next ball is a quarter of a block away, and no ball is that much bigger than another one
		int reach = radius.length / 4 + 2;
		for (int n = 0; n < radius.length; n++) {
			for (int other = n + 1; other < radius.length && other <= n + reach && radius[n] > 0; other++) {
				if (radius[other] <= 0) continue;
				double awayX = x[n] - x[other], awayY = y[n] - y[other], awayZ = z[n] - z[other], bigger = radius[n] - radius[other];
				if (bigger * bigger > awayX * awayX + awayY * awayY + awayZ * awayZ) radius[bigger > 0 ? other : n] = -1;
			}
		}
	}

	/** The blocks that belong to one clump. */
	private static final class Clump {
		private final WorldGenLevel level;
		private final RandomSource random;
		private final OreConfiguration ore;
		private final List<OreConfiguration.TargetBlockState> kinds;
		private final int left, bottom, front, width, height;
		final BulkSectionAccess cubes;
		/** Up to three chunks in each direction. A clump is not longer than 26 blocks. */
		private final LevelChunkSection[] near = new LevelChunkSection[27];
		/** Which ones of them were looked up, one bit for each. */
		private int lookedUp;
		/** The blocks that were looked at already. There is a number for each row of them that goes to the back, with one bit for each block. */
		private final long[] seen;
		private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		/** The kinds of blocks that came up last, and which rules of the ore fit for them, one bit for each. */
		private final BlockState[] states = new BlockState[4];
		private final long[] fits = new long[states.length];
		private int kindsOfBlocks;
		/** How far the blocks are from the middle of a ball. One is its edge. */
		private final double[] awayY, awayZ;
		boolean placed;

		Clump(WorldGenLevel level, RandomSource random, OreConfiguration ore, int left, int bottom, int front, int width, int height) {
			this.level = level;
			this.random = random;
			this.ore = ore;
			this.left = left;
			this.bottom = bottom;
			this.front = front;
			this.width = width;
			this.height = height;
			kinds = ore.targetStates;
			cubes = new BulkSectionAccess(level);
			seen = new long[width * height];
			awayY = new double[height + 1];
			awayZ = new double[width + 1];
		}

		void add(double x, double y, double z, double radius) {
			int fromX = Math.max(Mth.floor(x - radius), left), toX = Math.max(Mth.floor(x + radius), fromX), fromY = Math.max(Mth.floor(y - radius), bottom), toY = Math.max(Mth.floor(y + radius), fromY),
					fromZ = Math.max(Mth.floor(z - radius), front), toZ = Math.max(Mth.floor(z + radius), fromZ);
			int lowest = Math.max(fromY, level.getMinY()), highest = Math.min(toY, level.getMaxY());
			squares(awayY, fromY, toY, y, radius);
			squares(awayZ, fromZ, toZ, z, radius);
			// In every row, the blocks inside of the ball are around this one. From one row to the next, not much changes.
			int middle = Mth.floor(z) - fromZ, first = middle, last = middle;
			for (int blockX = fromX; blockX <= toX; blockX++) {
				double partX = (blockX + 0.5 - x) / radius, awayX = partX * partX;
				if (!(awayX < 1)) continue;
				for (int blockY = lowest; blockY <= highest; blockY++) {
					double away = awayX + awayY[blockY - fromY];
					if (!(away + awayZ[middle] < 1)) continue;
					while (first > 0 && away + awayZ[first - 1] < 1) first--;
					while (!(away + awayZ[first] < 1)) first++;
					while (last < toZ - fromZ && away + awayZ[last + 1] < 1) last++;
					while (!(away + awayZ[last] < 1)) last--;
					int row = (blockX - left) * height + blockY - bottom;
					long blocks = -1L >>> 63 - last + first << first + fromZ - front & ~seen[row];
					if (blocks == 0) continue;
					seen[row] |= blocks;
					changeRow(blockX, blockY, blocks);
				}
			}
		}

		private static void squares(double[] away, int from, int to, double middle, double radius) {
			for (int i = 0; i <= to - from; i++) {
				double part = (from + i + 0.5 - middle) / radius;
				away[i] = part * part;
			}
		}

		private void changeRow(int x, int y, long blocks) {
			int row = ((x >> 4) - (left >> 4)) * 9 + ((y >> 4) - (bottom >> 4)) * 3 - (front >> 4);
			for (; blocks != 0; blocks &= blocks - 1) {
				int z = front + Long.numberOfTrailingZeros(blocks), number = row + (z >> 4);
				pos.set(x, y, z);
				if ((lookedUp >>> number & 1) == 0) {
					lookedUp |= 1 << number;
					near[number] = level.ensureCanWrite(pos) ? cubes.getSection(pos) : null;
				}
				if (near[number] != null) change(near[number], near[number].getBlockState(x & 15, y & 15, z & 15));
			}
		}

		private void change(LevelChunkSection cube, BlockState state) {
			for (long left = fits(state); left != 0; left &= left - 1) {
				OreConfiguration.TargetBlockState kind = kinds.get(Long.numberOfTrailingZeros(left));
				if (ore.discardChanceOnAirExposure > 0 && !OreFeature.canPlaceOre(state, cubes::getBlockState, random, ore, kind, pos)) continue;
				cube.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, kind.state, false);
				placed = true;
				return;
			}
		}

		private long fits(BlockState state) {
			for (int n = 0; n < states.length; n++) if (states[n] == state) return fits[n];
			int slot = kindsOfBlocks++ % states.length;
			long some = 0;
			for (int n = 0; n < kinds.size(); n++) if (kinds.get(n).target.test(state, random)) some |= 1L << n;
			states[slot] = state;
			return fits[slot] = some;
		}
	}
}
