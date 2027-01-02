package dev.pneumono.client.mixin;

import dev.pneumono.client.platform.GroundRecipe;
import dev.pneumono.client.platform.LandHeights;
import dev.pneumono.core.HeightMemory;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Every dimension of a world has one of these. */
@Mixin(RandomState.class)
abstract class RandomStateMixin implements LandHeights.Keeper, GroundRecipe.Keeper {
	@Shadow @Final private NoiseRouter router;

	@Unique private HeightMemory pneumono$heights;
	@Unique private GroundRecipe pneumono$recipe;

	@Override
	public synchronized HeightMemory pneumono$heights() {
		if (pneumono$heights == null) pneumono$heights = new HeightMemory();
		return pneumono$heights;
	}

	@Override
	public synchronized GroundRecipe pneumono$recipe() {
		if (pneumono$recipe == null) pneumono$recipe = GroundRecipe.read(router);
		return pneumono$recipe;
	}
}
