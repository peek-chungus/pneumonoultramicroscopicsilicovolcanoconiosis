package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import dev.pneumono.client.early.SavedLand;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells light that spread or went away from light that was only read from a file, see {@link SavedLand}. */
@Mixin(LayerLightSectionStorage.class)
abstract class LayerLightSectionStorageMixin {
	@Shadow @Final protected LightChunkGetter chunkSource;
	/** The chunks whose light the engine has changed since it last told anybody. */
	@Unique private final LongOpenHashSet pneumono$changed = new LongOpenHashSet();
	/** The last one of them. This is asked for every single block. */
	@Unique private long pneumono$last = Long.MAX_VALUE;

	@Inject(method = "setStoredLevel", at = @At("HEAD"))
	private void pneumono$change(long block, int level, CallbackInfo info) {
		long chunk = SectionPos.getZeroNode(SectionPos.blockToSection(block));
		if (chunk != pneumono$last) pneumono$changed.add(pneumono$last = chunk);
	}

	/**
	 * The new light can be seen, and saved, from the middle of this method on. Noted before that, because a chunk that is saved right after it
	 * has to be written, and once more afterwards, because a chunk that was saved right before it was written with the old light.
	 */
	@Inject(method = "swapSectionMap", at = @At("HEAD"))
	private void pneumono$note(CallbackInfo info) {
		if (pneumono$changed.isEmpty() || !(chunkSource instanceof SavedLand.Chunks server) || !Modules.FAST_WORLD_LOAD.on()) return;
		pneumono$changed.forEach(chunk -> server.pneumono$lightChanges(SectionPos.x(chunk), SectionPos.z(chunk)));
	}

	@WrapOperation(method = "swapSectionMap", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LightChunkGetter;onLightUpdate(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/SectionPos;)V"))
	private void pneumono$tell(LightChunkGetter chunks, LightLayer kind, SectionPos part, Operation<Void> update) {
		if (chunks instanceof SavedLand.Chunks server && Modules.FAST_WORLD_LOAD.on() && !pneumono$changed.contains(SectionPos.getZeroNode(part.asLong()))) {
			server.pneumono$lightArrived(kind, part);
		} else {
			update.call(chunks, kind, part);
		}
	}

	@Inject(method = "swapSectionMap", at = @At("RETURN"))
	private void pneumono$told(CallbackInfo info) {
		pneumono$note(info);
		pneumono$changed.clear();
		pneumono$last = Long.MAX_VALUE;
	}
}
