package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.early.EarlyWorld;
import dev.pneumono.client.early.Planting;
import dev.pneumono.client.early.SavedLand;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTaskDispatcher;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** When a server stops, it finishes, saves and unloads all of its chunks. A world that nobody wants can skip that. */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin implements Planting.Has, SavedLand.Files {
	@Shadow @Final private ChunkTaskDispatcher worldgenTaskDispatcher;
	@Unique private Planting pneumono$planting;
	/** Chunks whose light has changed since they were last saved. */
	@Unique private final Set<Long> pneumono$newLight = ConcurrentHashMap.newKeySet();

	@Inject(method = "<init>", at = @At("RETURN"))
	private void pneumono$prepare(CallbackInfo info) {
		pneumono$planting = new Planting(((ChunkTaskDispatcherAccess) worldgenTaskDispatcher).pneumono$thread()::schedule);
	}

	@Override
	public Planting pneumono$planting() {
		return pneumono$planting;
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void pneumono$stopPlanting(CallbackInfo info) {
		pneumono$planting.close();
	}

	/** Tells {@link SerializableChunkDataMixin} that this chunk did not have to be converted from an older version of the game. */
	@WrapMethod(method = "upgradeChunkTag(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;")
	private CompoundTag pneumono$noteVersion(CompoundTag file, Operation<CompoundTag> original) {
		boolean current = NbtUtils.getDataVersion(file, -1) == SharedConstants.getCurrentVersion().dataVersion().version();
		CompoundTag converted = original.call(file);
		if (current) converted.putBoolean(SavedLand.CURRENT, true);
		return converted;
	}

	@Override
	public void pneumono$hasToBeSaved(int x, int z) {
		pneumono$newLight.add(pneumono$key(x, z));
	}

	@Unique
	private static long pneumono$key(int x, int z) {
		return x & 0xFFFFFFFFL | (long) z << 32;
	}

	@Inject(method = "save", at = @At("HEAD"))
	private void pneumono$withNewLight(ChunkAccess chunk, CallbackInfoReturnable<Boolean> info) {
		if (pneumono$newLight.remove(pneumono$key(chunk.getPos().getMinBlockX() >> 4, chunk.getPos().getMinBlockZ() >> 4))) chunk.markUnsaved();
	}

	@Inject(method = "hasWork", at = @At("HEAD"), cancellable = true)
	private void pneumono$nothingToFinish(CallbackInfoReturnable<Boolean> info) {
		if (EarlyWorld.discarding()) info.setReturnValue(false);
	}

	@Inject(method = "saveAllChunks", at = @At("HEAD"), cancellable = true)
	private void pneumono$nothingToSave(CallbackInfo info) {
		if (EarlyWorld.discarding()) info.cancel();
	}
}
