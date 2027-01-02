package dev.pneumono.client.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChunkMap.class)
public interface ChunkMapAccess {
	/** Runs things on the server thread, also while that waits for a chunk. */
	@Accessor("mainThreadExecutor")
	BlockableEventLoop<Runnable> pneumono$serverThread();
}
