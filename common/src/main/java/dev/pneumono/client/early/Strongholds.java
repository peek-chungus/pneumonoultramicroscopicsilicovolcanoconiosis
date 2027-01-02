package dev.pneumono.client.early;

import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Where the strongholds of a world can be, and where they are. The second takes much longer to find out. */
public interface Strongholds {
	/** The strongholds that can be in this chunk, or null if only the game knows. */
	@Nullable List<ChunkPos> pneumono$near(ConcentricRingsStructurePlacement strongholds, int chunkX, int chunkZ);

	/** Whether work for the background threads is waiting in line. */
	static boolean coresAreBusy() {
		return Util.backgroundExecutor().service() instanceof ForkJoinPool pool && (pool.hasQueuedSubmissions() || pool.getQueuedTaskCount() > 0);
	}

	/** One of the places that the game picks. The stronghold ends up somewhere around it, where the biome is right. */
	final class Place {
		/** The game looks at most 112 blocks away. */
		private static final int CHUNKS = 7;

		private final int chunkX, chunkZ;
		private final Supplier<ChunkPos> search;
		private final AtomicBoolean started = new AtomicBoolean();
		private final CompletableFuture<ChunkPos> stronghold = new CompletableFuture<>();

		public Place(int chunkX, int chunkZ, Supplier<ChunkPos> search) {
			this.chunkX = chunkX;
			this.chunkZ = chunkZ;
			this.search = search;
		}

		public boolean canBeIn(int x, int z) {
			return Math.abs(chunkX - x) <= CHUNKS && Math.abs(chunkZ - z) <= CHUNKS;
		}

		/** Done once {@link #find} was called. */
		public CompletableFuture<ChunkPos> stronghold() {
			return stronghold;
		}

		/** Looks for the right biome, or waits for the thread that is doing it already. */
		public ChunkPos find() {
			if (started.compareAndSet(false, true)) {
				try {
					stronghold.complete(search.get());
				} catch (Throwable e) {
					stronghold.completeExceptionally(e);
				}
			}
			return stronghold.join();
		}
	}
}
