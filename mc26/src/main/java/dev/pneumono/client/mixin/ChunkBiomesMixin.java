package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import dev.pneumono.core.NearestPoint;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives every block of a chunk its biome. A biome is known for one point in every 4x4x4 blocks, and close to a border a block gets the one
 * of the nearest point. The points are moved a bit at random, so that borders are ragged. Most of them are far from any border, though,
 * and never needed.
 */
@Mixin(CachedChunkBiomeResolver.class)
abstract class ChunkBiomesMixin {
	@Unique private static final int POINTS = 6;

	@Shadow @Final private Holder<Biome>[] noiseBiomes;
	@Shadow @Final private double[] fiddle;
	@Shadow @Final private int ySize;
	@Shadow @Final private int minQuartX;
	@Shadow @Final private int minQuartY;
	@Shadow @Final private int minQuartZ;
	@Unique private boolean pneumono$moveLater;
	@Unique private long pneumono$seed;
	@Unique private NearestPoint pneumono$nearest;

	@Shadow
	private int getIndex(int x, int y, int z) {
		throw new AssertionError();
	}

	@Inject(method = "fill", at = @At("HEAD"))
	private void pneumono$moveLater(NoiseBiomeResolver biomes, long seed, CallbackInfo info) {
		pneumono$moveLater = Modules.FAST_WORLD_LOAD.on();
		pneumono$seed = seed;
	}

	@WrapOperation(method = "fill", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeManager;prepareFiddleSeed(JIII)J"))
	private long pneumono$noFirst(long seed, int x, int y, int z, Operation<Long> game) {
		return pneumono$moveLater ? 0 : game.call(seed, x, y, z);
	}

	@WrapOperation(method = "fill", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeManager;nextFiddleSeed(JJ)J"))
	private long pneumono$noNext(long seed, long last, Operation<Long> game) {
		return pneumono$moveLater ? 0 : game.call(seed, last);
	}

	@WrapOperation(method = "fill", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeManager;getFiddle(J)D"))
	private double pneumono$notMoved(long random, Operation<Double> game) {
		return pneumono$moveLater ? 0 : game.call(random);
	}

	@Inject(method = "getFiddledDistance", at = @At("HEAD"))
	private void pneumono$moveFirst(int point, double x, double y, double z, CallbackInfoReturnable<Double> info) {
		pneumono$move(point);
	}

	@Unique
	private void pneumono$move(int point) {
		int n = point * 3;
		if (!pneumono$moveLater || fiddle[n] != 0 || fiddle[n + 1] != 0 || fiddle[n + 2] != 0) return;
		int column = point / ySize;
		long random = BiomeManagerAccess.pneumono$first(pneumono$seed, minQuartX + column / POINTS, minQuartY + point % ySize, minQuartZ + column % POINTS);
		fiddle[n] = BiomeManagerAccess.pneumono$move(random);
		random = BiomeManagerAccess.pneumono$next(pneumono$seed, random);
		fiddle[n + 1] = BiomeManagerAccess.pneumono$move(random);
		random = BiomeManagerAccess.pneumono$next(pneumono$seed, random);
		fiddle[n + 2] = BiomeManagerAccess.pneumono$move(random);
	}

	/** Up to 4x4x4 blocks with the same eight points around them. */
	@WrapMethod(method = "fillWithQuery")
	private void pneumono$border(PalettedContainer<Holder<Biome>> biomes, int minX, int minY, int minZ, int fromX, int fromY, int fromZ, int toX, int toZ, int toY, Operation<Void> game) {
		if (!Modules.FAST_WORLD_LOAD.on()) {
			game.call(biomes, minX, minY, minZ, fromX, fromY, fromZ, toX, toZ, toY);
			return;
		}
		if (pneumono$nearest == null) pneumono$nearest = new NearestPoint();
		int left = (minX + fromX - 2 >> 2) - minQuartX, bottom = (minY + fromY - 2 >> 2) - minQuartY, front = (minZ + fromZ - 2 >> 2) - minQuartZ;
		int[] around = new int[8];
		for (int n = 0; n < around.length; n++) {
			int point = around[n] = getIndex(left + (n >> 2), bottom + (n >> 1 & 1), front + (n & 1));
			pneumono$move(point);
			pneumono$nearest.move(n, fiddle[point * 3], fiddle[point * 3 + 1], fiddle[point * 3 + 2]);
		}
		for (int x = fromX; x <= toX; x++) {
			for (int z = fromZ; z <= toZ; z++) {
				for (int y = fromY; y <= toY; y++) biomes.setUnchecked(x, y, z, noiseBiomes[around[pneumono$nearest.to(minX + x - 2 & 3, minY + y - 2 & 3, minZ + z - 2 & 3)]]);
			}
		}
	}
}
