package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.world.SignalMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RedStoneWireBlock.class)
abstract class WireSidesMixin {
	/** A wire powers only the blocks that it leads to. The game looks at up to 13 blocks around it to find out which ones those are. */
	@WrapOperation(method = "getSignal", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/RedStoneWireBlock;getConnectionState(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState pneumono$remember(RedStoneWireBlock wire, BlockGetter level, BlockState state, BlockPos pos, Operation<BlockState> original) {
		return level instanceof SignalMemory.Has has ? has.pneumono$signals().wireSides(pos, () -> original.call(wire, level, state, pos)) : original.call(wire, level, state, pos);
	}
}
