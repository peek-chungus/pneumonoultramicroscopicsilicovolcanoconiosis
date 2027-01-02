package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.pneumono.client.Modules;
import dev.pneumono.client.early.SavedLand;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A finished chunk from the disk. */
@Mixin(ImposterProtoChunk.class)
abstract class ImposterProtoChunkMixin {
	/**
	 * While the game hands the light of a chunk to the light engine, it says that the light is not correct, and afterwards that it is.
	 * Both count as a change. If the light came from the file, it was correct all the time, see {@link SavedLand}.
	 */
	@WrapWithCondition(method = "setLightCorrect", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;setLightCorrect(Z)V"))
	private boolean pneumono$changes(LevelChunk chunk, boolean correct) {
		return chunk.isUnsaved() || !chunk.isLightCorrect() || !Modules.FAST_WORLD_LOAD.on();
	}
}
