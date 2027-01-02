package dev.pneumono.client.world;

import dev.pneumono.client.Modules;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Set;

/**
 * Cartographer villagers sell maps to places like ocean monuments. When one learns such a trade, the game looks for the nearest one,
 * and the world stops until it is found. 1.21.11 first works out how high the ground is, which takes long, and only then asks whether
 * the biome there is the right one, which it hardly ever is.
 *
 * <p>This asks for the biome first: if it is the wrong one at every height, the ground does not matter. 26.4.1 does the same by itself.
 */
public final class StructureBiomes {
	/** These stand in the middle of their chunk, on the ground. */
	private static final Set<StructureType<?>> IN_THE_MIDDLE = Set.of(StructureType.SWAMP_HUT, StructureType.IGLOO, StructureType.BURIED_TREASURE, StructureType.OCEAN_MONUMENT,
			StructureType.DESERT_PYRAMID, StructureType.JUNGLE_TEMPLE, StructureType.OCEAN_RUIN, StructureType.SHIPWRECK);
	/** And these start at block 7 of theirs. */
	private static final Set<StructureType<?>> AT_SEVEN = Set.of(StructureType.WOODLAND_MANSION, StructureType.END_CITY);

	/** For tests: how many places were ruled out. */
	public static volatile int ruledOut;

	private StructureBiomes() {}

	/** Whether the structure cannot be in this chunk, because all biomes it could get are wrong. */
	public static boolean allWrong(StructureType<?> type, Structure.GenerationContext context) {
		boolean seven = AT_SEVEN.contains(type);
		if (!seven && !IN_THE_MIDDLE.contains(type)) return false;
		int x = seven ? context.chunkPos().getBlockX(7) : context.chunkPos().getMiddleBlockX(), z = seven ? context.chunkPos().getBlockZ(7) : context.chunkPos().getMiddleBlockZ();
		// The highest block of the ground. Without any ground it is the one below the world.
		return allWrong(context, x, z, -1);
	}

	/** The same for a structure that starts at this place, and so far above the first free block. */
	public static boolean allWrong(Structure.GenerationContext context, int x, int z, int above) {
		if (!Modules.FAST_WORLDS.on() || !(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)) return false;
		LevelHeightAccessor world = context.heightAccessor();
		int lowest = QuartPos.fromBlock(world.getMinY() + above), highest = QuartPos.fromBlock(world.getMaxY() + 1 + above);
		int quartX = QuartPos.fromBlock(x), quartZ = QuartPos.fromBlock(z);
		for (int quartY = lowest; quartY <= highest; quartY++) {
			if (context.validBiome().test(generator.getBiomeSource().getNoiseBiome(quartX, quartY, quartZ, context.randomState().sampler()))) return false;
		}
		ruledOut++;
		return true;
	}
}
