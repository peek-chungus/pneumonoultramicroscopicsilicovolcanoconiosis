package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.pneumono.client.early.SavedLand;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkHolder.class)
abstract class ChunkHolderMixin implements SavedLand.Chunk {
	/** Set while the game hears about light that is in the chunk's file already. Only the server thread gets here. */
	@Unique private boolean pneumono$arriving;

	@Shadow public abstract boolean sectionLightChanged(LightLayer kind, int height);

	@Override
	public boolean pneumono$lightArrived(LightLayer kind, int height) {
		pneumono$arriving = true;
		try {
			return sectionLightChanged(kind, height);
		} finally {
			pneumono$arriving = false;
		}
	}

	@WrapWithCondition(method = "sectionLightChanged", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;markUnsaved()V"))
	private boolean pneumono$hasToBeSaved(ChunkAccess chunk) {
		return !pneumono$arriving;
	}
}
