package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.core.HeightMemory;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

/**
 * Before it puts water into the caves of a chunk, the game wants to know how high the land will be there, and up to three chunks around. It works that out for every chunk again. This remembers it, so
 * a chunk already knows most of it from its neighbours. The game asks for every fourth block.
 */
public final class LandHeights implements DensitySampler {
	/** Where the heights of a dimension are kept. */
	public interface Keeper {
		HeightMemory pneumono$heights(DensityFunction formula);
	}

	private final DensitySampler game;
	private final HeightMemory memory;

	private LandHeights(DensitySampler game, HeightMemory memory) {
		this.game = game;
		this.memory = memory;
	}

	/** The same numbers, with a memory for the ones from this formula. */
	public static DensitySamplerSet remember(DensitySamplerSet numbers, DensityFunction formula, RandomState random, SamplerContext context) {
		Blender old = context.getField(Blender.CONTEXT_KEY);
		if (!Modules.FAST_WORLD_LOAD.on() || !OnlyTheGame.MAKES_LAND || old != null && !old.isEmpty()) return numbers;
		HeightMemory memory = ((Keeper) (Object) random).pneumono$heights(formula);
		return part -> {
			Bound all = numbers.get(part);
			return part == formula ? new Bound(new LandHeights(all.sampler(), memory), all.context()) : all;
		};
	}

	@Override
	public float sampleValue(SamplerContext context, int x, int y, int z) {
		int known = memory.get(x >> 2, z >> 2);
		if (known != HeightMemory.UNKNOWN) return known;
		int height = Mth.floor(game.sampleValue(context, x, y, z));
		memory.put(x >> 2, z >> 2, height);
		return height;
	}

	@Override
	public void sampleVolume(SamplerContext context, DensityBuffer heights, DensityVolume places) {
		int left = places.sizeX(), right = -1, front = places.sizeZ(), back = -1;
		for (int x = 0; x < places.sizeX(); x++) {
			for (int z = 0; z < places.sizeZ(); z++) {
				int known = memory.get(places.blockX(x) >> 2, places.blockZ(z) >> 2);
				if (known != HeightMemory.UNKNOWN) {
					heights.set(places.indexUnchecked(x, 0, z), known);
					continue;
				}
				left = Math.min(left, x);
				right = x;
				front = Math.min(front, z);
				back = Math.max(back, z);
			}
		}
		if (right < 0) return;
		DensityVolume missing = new DensityVolume(right - left + 1, 1, back - front + 1, places.blockX(left), places.minBlockY(), places.blockZ(front), places.stepBlockX(), places.stepBlockY(), places.stepBlockZ());
		try (ScopedDensityBuffer found = context.acquireBuffer(missing)) {
			game.sampleVolume(context, found, missing);
			for (int x = left; x <= right; x++) {
				for (int z = front; z <= back; z++) {
					int height = Mth.floor(found.get(missing.indexUnchecked(x - left, 0, z - front)));
					heights.set(places.indexUnchecked(x, 0, z), height);
					memory.put(places.blockX(x) >> 2, places.blockZ(z) >> 2, height);
				}
			}
		}
	}
}
