package dev.pneumono.test.mixin;

import dev.pneumono.test.RandomBlocksTest;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts how often the client asks whether a place is wet, for {@link RandomBlocksTest}. */
@Mixin(Level.class)
abstract class WaterProbe {
	@Inject(method = "getFluidState", at = @At("HEAD"))
	private void pneumono$count(BlockPos place, CallbackInfoReturnable<FluidState> info) {
		if (((Level) (Object) this).isClientSide()) RandomBlocksTest.water++;
	}
}
