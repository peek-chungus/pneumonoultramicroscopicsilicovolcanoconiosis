package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.Lakes;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.client.mixin.NoiseBasedAquiferAccess;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import org.jspecify.annotations.Nullable;

/** What is different in this version about {@link Lakes}. */
public final class CaveWater extends Lakes {
	private final Aquifer game;
	private boolean flows;

	private CaveWater(Aquifer game) {
		super((NoiseBasedAquiferAccess) game);
		this.game = game;
	}

	public static Aquifer of(Aquifer game) {
		return Modules.FAST_WORLD_LOAD.on() && OnlyTheGame.MAKES_LAND && game instanceof NoiseBasedAquiferAccess && !SharedConstants.DEBUG_DISABLE_FLUID_GENERATION ? new CaveWater(game) : game;
	}

	@Override
	protected @Nullable BlockState ask(int x, int y, int z) {
		return game.computeSubstance(x, y, z, 0);
	}

	/** Nothing where there is rock. */
	@Override
	public @Nullable BlockState computeSubstance(int x, int y, int z, double rock) {
		flows = false;
		if (rock > 0) return null;
		BlockState clear = look(x, y, z);
		if (clear != null) return clear;
		BlockState found = game.computeSubstance(x, y, z, rock);
		flows = game.shouldScheduleFluidUpdate();
		return found;
	}

	@Override
	public boolean shouldScheduleFluidUpdate() {
		return flows;
	}
}
