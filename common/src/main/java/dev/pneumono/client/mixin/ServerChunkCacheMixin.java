package dev.pneumono.client.mixin;

import dev.pneumono.client.early.EarlyServer;
import dev.pneumono.client.early.SavedLand;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin implements SavedLand.Chunks {
	@Shadow @Final private ServerLevel level;
	@Shadow @Final public ChunkMap chunkMap;
	@Shadow @Final private Set<ChunkHolder> chunkHoldersToBroadcast;

	@Shadow private ChunkHolder getVisibleChunkIfPresent(long chunk) {
		throw new AssertionError();
	}

	/** The same as {@code onLightUpdate}, except that the chunk does not have to be saved. */
	@Override
	public void pneumono$lightArrived(LightLayer kind, SectionPos part) {
		((ChunkMapAccess) chunkMap).pneumono$serverThread().execute(() -> {
			ChunkHolder chunk = getVisibleChunkIfPresent(part.x() & 0xFFFFFFFFL | (long) part.z() << 32);
			if (chunk != null && ((SavedLand.Chunk) chunk).pneumono$lightArrived(kind, part.y())) chunkHoldersToBroadcast.add(chunk);
		});
	}

	@Override
	public void pneumono$lightChanges(int x, int z) {
		((SavedLand.Files) chunkMap).pneumono$hasToBeSaved(x, z);
	}

	/** The server keeps calling this while it waits for a chunk. */
	@Inject(method = "runDistanceManagerUpdates", at = @At("HEAD"))
	private void pneumono$checkpoint(CallbackInfoReturnable<Boolean> info) {
		if (level.getServer() instanceof EarlyServer server) server.checkpoint();
	}
}
