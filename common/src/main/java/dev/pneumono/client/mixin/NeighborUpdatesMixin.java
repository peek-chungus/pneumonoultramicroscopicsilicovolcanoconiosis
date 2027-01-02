package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.world.SignalMemory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(CollectingNeighborUpdater.class)
abstract class NeighborUpdatesMixin {
	@Shadow @Final private Level level;

	@WrapMethod(method = "runUpdates")
	private void pneumono$rememberSignals(Operation<Void> original) {
		if (level instanceof SignalMemory.Has has && has.pneumono$signals().start()) {
			try {
				original.call();
			} finally {
				has.pneumono$signals().end();
			}
		} else {
			original.call();
		}
	}
}
