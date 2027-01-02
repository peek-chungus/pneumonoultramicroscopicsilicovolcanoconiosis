package dev.pneumono.client.mixin;

import dev.pneumono.client.platform.LandHeights;
import dev.pneumono.core.HeightMemory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Every dimension of a world has one of these. */
@Mixin(RandomState.class)
abstract class RandomStateMixin implements LandHeights.Keeper {
	@Unique private DensityFunction pneumono$formula;
	@Unique private HeightMemory pneumono$heights;

	@Override
	public synchronized HeightMemory pneumono$heights(DensityFunction formula) {
		if (pneumono$formula != formula) {
			pneumono$formula = formula;
			pneumono$heights = new HeightMemory();
		}
		return pneumono$heights;
	}
}
