package dev.pneumono.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;

/**
 * In every tick, the game picks 1,334 blocks near you at random and lets them make particles and sounds, like torches, leaves and water do. Most
 * of them are air or stone and do nothing. This finds them with less work: with random numbers that don't have to be safe for other threads,
 * without looking for the same block again to see if it is wet, and without looking up the biome if none around has particles in its air.
 */
public final class RandomBlocks {
	/** The game picks blocks up to 32 away, and a block near the edge of a biome can belong to the one next to it. */
	private static final int FAR = 32 + 8;
	/** Another mod could have an own way to say what is wet or what is in the air. */
	private static final boolean OTHER_WATER = OtherMods.change(Level.class) || OtherMods.change(LevelChunk.class) || OtherMods.change(LevelChunkSection.class);
	private static final boolean OTHER_AIR = OtherMods.change(EnvironmentAttributeSystem.class);
	private static final RandomSource NUMBERS = new SingleThreadedRandomSource(RandomSupport.generateUniqueSeed());

	private static boolean on, clear;

	private RandomBlocks() {}

	/** Before the game picks the blocks around a place. */
	public static void start(ClientLevel level, int x, int y, int z) {
		on = !PneumonoClient.BASELINE && Modules.FAST_DRAWING.on();
		clear = on && !OTHER_AIR && clear(level, x, y, z);
	}

	public static void end() {
		on = clear = false;
	}

	public static RandomSource numbers(RandomSource game) {
		return on ? NUMBERS : game;
	}

	/** Whether a block says itself if it is wet. */
	public static boolean ownWater() {
		return on && !OTHER_WATER;
	}

	/** Whether the air around has no particles, like spores or ash. */
	public static boolean clear() {
		return clear;
	}

	private static boolean clear(ClientLevel level, int x, int y, int z) {
		// The biome is the only thing that is different from place to place, so without those biomes it is the same everywhere.
		if (!level.environmentAttributes().getValue(EnvironmentAttributes.AMBIENT_PARTICLES, new BlockPos(x, y, z)).isEmpty()) return false;
		int fromY = part(level, y - FAR), toY = part(level, y + FAR);
		int toX = SectionPos.blockToSectionCoord(x + FAR), toZ = SectionPos.blockToSectionCoord(z + FAR);
		for (int partX = SectionPos.blockToSectionCoord(x - FAR); partX <= toX; partX++) {
			for (int partZ = SectionPos.blockToSectionCoord(z - FAR); partZ <= toZ; partZ++) {
				LevelChunk chunk = level.getChunkSource().getChunk(partX, partZ, ChunkStatus.FULL, false);
				if (chunk == null) return false;
				for (int partY = fromY; partY <= toY; partY++) if (chunk.getSection(chunk.getSectionIndexFromSectionY(partY)).getBiomes().maybeHas(RandomBlocks::spores)) return false;
			}
		}
		return true;
	}

	/** Above and below the world, the outermost biome goes on. */
	private static int part(ClientLevel level, int y) {
		return Math.clamp(SectionPos.blockToSectionCoord(y), level.getMinSectionY(), level.getMaxSectionY());
	}

	private static boolean spores(Holder<Biome> biome) {
		return biome.value().getAttributes().contains(EnvironmentAttributes.AMBIENT_PARTICLES);
	}
}
