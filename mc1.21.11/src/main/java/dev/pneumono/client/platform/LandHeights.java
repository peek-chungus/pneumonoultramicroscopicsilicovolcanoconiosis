package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.core.HeightMemory;
import net.minecraft.world.level.levelgen.RandomState;
import org.jspecify.annotations.Nullable;

/**
 * Before it puts water into the caves of a chunk, the game wants to know how high the land will be there, and up to three chunks around. It works that out for every chunk again. This remembers it, so
 * a chunk already knows most of it from its neighbours. The game asks for every fourth block.
 */
public final class LandHeights {
	private LandHeights() {}

	/** Where the heights of a dimension are kept. */
	public interface Keeper {
		HeightMemory pneumono$heights();
	}

	public static @Nullable HeightMemory of(RandomState random) {
		return Modules.FAST_WORLD_LOAD.on() && OnlyTheGame.MAKES_LAND ? ((Keeper) (Object) random).pneumono$heights() : null;
	}
}
