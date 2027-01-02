package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.platform.CaveWater;
import dev.pneumono.client.platform.Ground;
import dev.pneumono.client.platform.LandHeights;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Works out the ground of one chunk. */
@Mixin(NoiseChunk.class)
abstract class NoiseChunkMixin {
	@Shadow @Final private RandomState randomState;
	@Shadow @Final @Mutable private DensityVolume volume;
	@Shadow @Final private SamplerContext samplerContext;
	@Shadow @Final private DensitySamplerSet cachingSamplers;
	@Shadow @Final private Aquifer aquifer;
	@Unique private int pneumono$fullHeight;

	@WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer$Config;create(Lnet/minecraft/world/level/levelgen/densityfunction/DensitySamplerSet;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"))
	private Aquifer pneumono$findDryCaves(Aquifer.Config water, DensitySamplerSet numbers, PositionalRandomFactory random, DensityVolume blocks, Aquifer.FluidPicker sea, Operation<Aquifer> game) {
		return CaveWater.of(game.call(water, LandHeights.remember(numbers, water.surfaceLevel(), randomState, samplerContext), random, blocks, sea));
	}

	@ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/densityfunction/DensitySamplerSet;get(Lnet/minecraft/world/level/levelgen/densityfunction/DensityFunction;)Lnet/minecraft/world/level/levelgen/densityfunction/DensitySampler$Bound;"), argsOnly = true)
	private DensityVolume pneumono$leaveOutTheSky(DensityVolume all, @Local(argsOnly = true) DensityFunction rock) {
		pneumono$fullHeight = all.sizeY();
		return volume = Ground.withoutSky(all, rock, cachingSamplers, samplerContext, aquifer);
	}

	/** The pillars of the badlands reach into the sky, and get built later. */
	@ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseColumn;<init>(II)V"), index = 1)
	private int pneumono$roomForPillars(int height) {
		return pneumono$fullHeight;
	}
}
