package dev.pneumono.client.early;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** A cube of 16x16x16 blocks in a chunk that is just being made. The game counts the blocks in it again each time it puts one in. Here they get counted once, when all of them are there. */
public interface NewSection {
	/** Not zero, because then the game takes the cube for nothing but air. */
	short SOME = 16 * 16 * 16;

	/** Puts a block in without counting it. */
	void pneumono$put(int x, int y, int z, BlockState block);

	/** Counts the blocks, if that is still to be done. */
	void pneumono$count();

	static void countAll(ChunkAccess chunk) {
		for (LevelChunkSection section : chunk.getSections()) ((NewSection) section).pneumono$count();
	}
}
