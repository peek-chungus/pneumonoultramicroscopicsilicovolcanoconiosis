package dev.pneumono.client.mixin;

import dev.pneumono.client.early.Strongholds;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(ConcentricRingsStructurePlacement.class)
abstract class StrongholdChunkMixin {
	/** The game asks this for every new chunk, and waits until it knows where all strongholds are. */
	@Inject(method = "isPlacementChunk", at = @At("HEAD"), cancellable = true)
	private void pneumono$onlyAskTheCloseOnes(ChunkGeneratorStructureState world, int chunkX, int chunkZ, CallbackInfoReturnable<Boolean> info) {
		List<ChunkPos> near = ((Strongholds) world).pneumono$near((ConcentricRingsStructurePlacement) (Object) this, chunkX, chunkZ);
		if (near != null) info.setReturnValue(near.contains(new ChunkPos(chunkX, chunkZ)));
	}
}
