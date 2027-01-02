package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.RandomBlocks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Finds the blocks around you that make particles with less work, see {@link RandomBlocks}. */
@Mixin(ClientLevel.class)
abstract class RandomBlocksMixin {
	@Inject(method = "animateTick", at = @At("HEAD"), require = 0)
	private void pneumono$start(int x, int y, int z, CallbackInfo info) {
		RandomBlocks.start((ClientLevel) (Object) this, x, y, z);
	}

	@Inject(method = "animateTick", at = @At("RETURN"), require = 0)
	private void pneumono$end(int x, int y, int z, CallbackInfo info) {
		RandomBlocks.end();
	}

	@ModifyReceiver(method = "doAnimateTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"), require = 0)
	private RandomSource pneumono$numbers(RandomSource game, int limit) {
		return RandomBlocks.numbers(game);
	}

	@WrapOperation(method = "doAnimateTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"), require = 0)
	private FluidState pneumono$water(ClientLevel level, BlockPos place, Operation<FluidState> find, @Local(ordinal = 0) BlockState block) {
		return RandomBlocks.ownWater() ? block.getFluidState() : find.call(level, place);
	}

	/** The game asks this only to leave out the air inside of full blocks. */
	@WrapOperation(method = "doAnimateTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;isCollisionShapeFullBlock(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Z"), require = 0)
	private boolean pneumono$noAir(BlockState block, BlockGetter level, BlockPos place, Operation<Boolean> full) {
		return RandomBlocks.clear() || full.call(block, level, place);
	}
}
