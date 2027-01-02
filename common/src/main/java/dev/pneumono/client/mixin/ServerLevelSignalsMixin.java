package dev.pneumono.client.mixin;

import dev.pneumono.client.world.SignalMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.SignalGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
abstract class ServerLevelSignalsMixin implements SignalGetter, SignalMemory.Has {
	@Unique private final SignalMemory pneumono$signals = new SignalMemory();

	@Override
	public SignalMemory pneumono$signals() {
		return pneumono$signals;
	}

	@Override
	public boolean hasNeighborSignal(BlockPos pos) {
		return pneumono$signals.isPowered(pos, () -> SignalGetter.super.hasNeighborSignal(pos));
	}
}
