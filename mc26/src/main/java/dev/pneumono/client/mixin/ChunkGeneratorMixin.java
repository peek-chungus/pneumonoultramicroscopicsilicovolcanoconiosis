package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.platform.ChunkClimate;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorMixin {
	@WrapOperation(method = "doCreateNoiseBiomes", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeSource;createResolverForChunk(Lnet/minecraft/world/level/biome/Climate$Sampler;IIIIII)Lnet/minecraft/world/level/biome/NoiseBiomeResolver;"))
	private NoiseBiomeResolver pneumono$pickBiomes(BiomeSource source, Climate.Sampler climate, int left, int bottom, int front, int sizeX, int sizeY, int sizeZ, Operation<NoiseBiomeResolver> game) {
		NoiseBiomeResolver picked = ChunkClimate.of(source, climate, left, bottom, front, sizeX, sizeY, sizeZ);
		return picked != null ? picked : game.call(source, climate, left, bottom, front, sizeX, sizeY, sizeZ);
	}
}
