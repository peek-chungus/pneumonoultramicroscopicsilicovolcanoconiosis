package dev.pneumono.client.mixin;

import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** How the game picks where a point has moved to. */
@Mixin(BiomeManager.class)
public interface BiomeManagerAccess {
	@Invoker("prepareFiddleSeed")
	static long pneumono$first(long seed, int x, int y, int z) {
		throw new AssertionError();
	}

	@Invoker("nextFiddleSeed")
	static long pneumono$next(long seed, long last) {
		throw new AssertionError();
	}

	@Invoker("getFiddle")
	static double pneumono$move(long random) {
		throw new AssertionError();
	}
}
