package dev.pneumono.client.mixin;

import dev.pneumono.client.platform.Ores;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ProtoChunk.class)
abstract class HighestLandMixin extends ChunkAccess implements Ores.Land {
	@Unique private int pneumono$highest = Integer.MAX_VALUE;

	private HighestLandMixin(ChunkPos pos, UpgradeData upgrade, LevelHeightAccessor height, PalettedContainerFactory containers, long time, LevelChunkSection @Nullable [] sections, @Nullable BlendingData blending) {
		super(pos, upgrade, height, containers, time, sections, blending);
	}

	/** After the caves, the game doesn't change this kind of height map anymore. */
	@Override
	public int pneumono$highest() {
		if (pneumono$highest != Integer.MAX_VALUE || !getPersistedStatus().isOrAfter(ChunkStatus.CARVERS)) return pneumono$highest;
		int highest = Integer.MIN_VALUE;
		for (int n = 0; n < 256; n++) highest = Math.max(highest, getHeight(Heightmap.Types.OCEAN_FLOOR_WG, n & 15, n >> 4));
		return pneumono$highest = highest;
	}
}
