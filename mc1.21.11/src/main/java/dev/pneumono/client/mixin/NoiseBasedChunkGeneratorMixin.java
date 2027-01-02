package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.early.NewSection;
import dev.pneumono.client.platform.ChunkClimate;
import dev.pneumono.client.platform.Ground;
import dev.pneumono.client.platform.GroundBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NoiseBasedChunkGenerator.class)
abstract class NoiseBasedChunkGeneratorMixin {
	@Shadow @Final private Holder<NoiseGeneratorSettings> settings;

	@ModifyArg(method = "doCreateBiomes", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;fillBiomesFromNoise(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;)V"))
	private BiomeResolver pneumono$pickBiomes(BiomeResolver game, Climate.Sampler climate, @Local(argsOnly = true) ChunkAccess chunk) {
		return ChunkClimate.of(game, climate, chunk);
	}

	/** Box by box instead of block by block, unless this kind of world is not known well enough. */
	@Inject(method = "doFill", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;initializeForFirstCellX()V"), cancellable = true)
	private void pneumono$fillBoxes(CallbackInfoReturnable<ChunkAccess> info, @Local(argsOnly = true) ChunkAccess chunk, @Local NoiseChunk ground) {
		GroundBuilder builder = ((GroundBuilder.Boxes) ground).pneumono$builder(chunk, settings.value().defaultBlock());
		if (builder == null) return;
		try {
			builder.build();
			info.setReturnValue(chunk);
		} catch (RuntimeException e) {
			((GroundBuilder.Boxes) ground).pneumono$startOver(e);
		}
	}

	/** Counts the blocks that were put in at once. */
	@Inject(method = "buildSurface(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/WorldGenerationContext;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/biome/BiomeManager;Lnet/minecraft/core/Registry;Lnet/minecraft/world/level/levelgen/blending/Blender;)V", at = @At("RETURN"))
	private void pneumono$countBlocks(CallbackInfo info, @Local(argsOnly = true) ChunkAccess chunk) {
		NewSection.countAll(chunk);
	}

	/** Starts below the sky. */
	@ModifyVariable(method = "doFill", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;initializeForFirstCellX()V"), argsOnly = true, ordinal = 1)
	private int pneumono$withoutTheSky(int layers, @Local NoiseChunk ground) {
		return Math.min(layers, ((Ground.Layers) ground).pneumono$layers());
	}
}
