package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.world.SignalMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.DefaultRedstoneWireEvaluator;
import net.minecraft.world.level.redstone.RedstoneWireEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DefaultRedstoneWireEvaluator.class)
abstract class WirePowerMixin extends RedstoneWireEvaluator {
	private WirePowerMixin() {
		super(null);
	}

	@WrapOperation(method = "updatePowerStrength", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/redstone/DefaultRedstoneWireEvaluator;calculateTargetStrength(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I"))
	private int pneumono$remember(DefaultRedstoneWireEvaluator wires, Level level, BlockPos pos, Operation<Integer> original) {
		if (!(level instanceof SignalMemory.Has has) || !has.pneumono$signals().isActive()) return original.call(wires, level, pos);
		return has.pneumono$signals().wirePower(pos, () -> getBlockSignal(level, pos), () -> getIncomingWireSignal(level, pos));
	}
}
