package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.pneumono.client.Modules;
import dev.pneumono.client.early.EarlyWorld;
import dev.pneumono.client.early.Strongholds;
import dev.pneumono.core.LaterTasks;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * When a world starts, the game picks 128 places for strongholds, and then looks for a fitting biome around each of them. That
 * keeps every core busy, on some computers for seconds, and the chunks around the player wait in line behind it. But a chunk
 * far away from all of these places can't have a stronghold, wherever they end up, and one that is close only has to know about
 * that place. So the rest waits until something asks for all of them, or until the cores have nothing else to do. They are in the
 * same places either way.
 */
@Mixin(ChunkGeneratorStructureState.class)
abstract class StrongholdsMixin implements Strongholds {
	/** By then the chunks around the player are usually there. */
	@Unique private static final int LATER_SECONDS = 10;
	/** Then it's time to know, even if there is always something else to do. */
	@Unique private static final int LATEST_SECONDS = 60;

	@Unique private final Map<ConcentricRingsStructurePlacement, List<Place>> pneumono$places = new ConcurrentHashMap<>();
	@Unique private LaterTasks pneumono$search;

	@WrapOperation(method = "generateRingPositions", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
	private CompletableFuture<ChunkPos> pneumono$putOff(Supplier<ChunkPos> find, Executor game, Operation<CompletableFuture<ChunkPos>> original,
			@Local(ordinal = 6) int chunkX, @Local(ordinal = 7) int chunkZ, @Share("places") LocalRef<List<Place>> places) {
		if (!Modules.FAST_WORLD_LOAD.on()) return original.call(find, game);
		if (pneumono$search == null) {
			LaterTasks search = pneumono$search = new LaterTasks(game);
			long latest = System.nanoTime() + TimeUnit.SECONDS.toNanos(LATEST_SECONDS);
			Executor later = CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS, game);
			CompletableFuture.delayedExecutor(LATER_SECONDS, TimeUnit.SECONDS, game).execute(() -> search.start(() -> Strongholds.coresAreBusy() && System.nanoTime() < latest, later));
		}
		Place place = new Place(chunkX, chunkZ, EarlyWorld.whileWanted(find, new ChunkPos(chunkX, chunkZ)));
		pneumono$search.execute(place::find);
		if (places.get() == null) places.set(new ArrayList<>());
		places.get().add(place);
		return place.stronghold();
	}

	@Inject(method = "generateRingPositions", at = @At("RETURN"))
	private void pneumono$rememberPlaces(Holder<StructureSet> set, ConcentricRingsStructurePlacement strongholds, CallbackInfoReturnable<CompletableFuture<List<ChunkPos>>> info,
			@Share("places") LocalRef<List<Place>> places) {
		if (places.get() != null) pneumono$places.put(strongholds, places.get());
	}

	@Override
	public @Nullable List<ChunkPos> pneumono$near(ConcentricRingsStructurePlacement strongholds, int chunkX, int chunkZ) {
		List<Place> places = pneumono$places.get(strongholds);
		return places == null ? null : places.stream().filter(place -> place.canBeIn(chunkX, chunkZ)).map(Place::find).toList();
	}

	@Inject(method = "getRingPositionsFor", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;ensureStructuresGenerated()V", shift = At.Shift.AFTER))
	private void pneumono$needed(CallbackInfoReturnable<List<ChunkPos>> info) {
		if (pneumono$search != null) pneumono$search.needed();
	}
}
