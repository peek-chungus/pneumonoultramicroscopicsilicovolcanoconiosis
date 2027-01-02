package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.SavedLand;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import it.unimi.dsi.fastutil.shorts.ShortList;

import java.util.List;
import java.util.Map;

/** A finished chunk that came out of its file exactly as it went in does not have to be written again, see {@link SavedLand}. */
@Mixin(SerializableChunkData.class)
abstract class SerializableChunkDataMixin {
	@Shadow @Final private ChunkStatus chunkStatus;
	@Shadow @Final private boolean lightCorrect;
	@Shadow @Final private UpgradeData upgradeData;
	@Shadow @Final private Map<Heightmap.Types, long[]> heightmaps;
	@Shadow @Final private ShortList[] postProcessingSections;
	@Shadow @Final private List<CompoundTag> entities;
	/** The file was written by this version of the game. An older one has to be written again, or it is converted at every visit. */
	@Unique private boolean pneumono$current;

	@Inject(method = "parse", at = @At("RETURN"))
	private static void pneumono$remember(LevelHeightAccessor height, PalettedContainerFactory factory, CompoundTag file, CallbackInfoReturnable<SerializableChunkData> info) {
		SerializableChunkDataMixin data = (SerializableChunkDataMixin) (Object) info.getReturnValue();
		if (data != null) data.pneumono$current = file.contains(SavedLand.CURRENT);
	}

	@Inject(method = "read", at = @At("RETURN"))
	private void pneumono$alreadySaved(CallbackInfoReturnable<ProtoChunk> info) {
		if (!(info.getReturnValue() instanceof ImposterProtoChunk finished) || !pneumono$current || !Modules.FAST_WORLD_LOAD.on()) return;
		if (pneumono$asInFile()) finished.getWrapped().tryMarkSaved();
	}

	/**
	 * False if the game still has something to do with this chunk that it only does once, or had to work out something that was missing.
	 * Water that waits to flow and leaves that wait to look for a log don't matter: they wait in the file as well. If they change
	 * nothing in the end, they do the same again at the next visit, just as when the game saves the chunk before it is their turn.
	 */
	@Unique
	private boolean pneumono$asInFile() {
		if (!lightCorrect || !upgradeData.isEmpty() || !entities.isEmpty()) return false;
		for (ShortList places : postProcessingSections) {
			if (places != null) return false;
		}
		return heightmaps.keySet().containsAll(chunkStatus.heightmapsAfter());
	}
}
