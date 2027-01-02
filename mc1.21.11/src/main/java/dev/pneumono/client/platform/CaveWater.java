package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.Lakes;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.client.mixin.NoiseBasedAquiferAccess;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.jspecify.annotations.Nullable;

/** What is different in this version about {@link Lakes}. */
public final class CaveWater extends Lakes {
	private final Aquifer game;
	/** Whether the fluid in the last gap may flow. */
	private boolean flows;
	/** The last gap has only air in it. Nobody has asked the game yet if fluids would flow there. */
	private boolean onlyAir;
	/** The next question is about that gap itself. */
	private boolean justFound;
	private int lastX, lastY, lastZ;

	private CaveWater(Aquifer game) {
		super((NoiseBasedAquiferAccess) game);
		this.game = game;
	}

	public static Aquifer of(Aquifer game) {
		return Modules.FAST_WORLD_LOAD.on() && OnlyTheGame.MAKES_LAND && game instanceof NoiseBasedAquiferAccess && !SharedConstants.DEBUG_DISABLE_FLUID_GENERATION ? new CaveWater(game) : game;
	}

	@Override
	protected @Nullable BlockState ask(int x, int y, int z) {
		return game.computeSubstance(new DensityFunction.SinglePointContext(x, y, z), 0);
	}

	/** What is in a gap, if that is clear without the exact number for the rock. */
	public @Nullable BlockState find(int x, int y, int z) {
		BlockState clear = look(x, y, z);
		flows = justFound = false;
		onlyAir = clear != null && clear.isAir();
		lastX = x;
		lastY = y;
		lastZ = z;
		return clear;
	}

	/** All of the chunk is filled, and caves get dug next. */
	public void filled() {
		justFound = false;
	}

	/** The last block was rock. */
	public void nothingFlows() {
		flows = onlyAir = false;
	}

	/** The long way. */
	public @Nullable BlockState askGame(DensityFunction.FunctionContext block, double rock) {
		BlockState found = game.computeSubstance(block, rock);
		flows = game.shouldScheduleFluidUpdate();
		onlyAir = false;
		return found;
	}

	/** Nothing where there is rock. */
	@Override
	public @Nullable BlockState computeSubstance(DensityFunction.FunctionContext block, double rock) {
		if (rock > 0) {
			nothingFlows();
			return null;
		}
		BlockState clear = find(block.blockX(), block.blockY(), block.blockZ());
		if (clear == null) return askGame(block, rock);
		justFound = true;
		return clear;
	}

	/**
	 * For a gap, the game always asks what is in it first, and it makes no difference for air. But when it digs caves, it puts lava at the
	 * bottom without asking about that place. So there it gets the answer for the last gap again, and then that has to be the right one.
	 */
	@Override
	public boolean shouldScheduleFluidUpdate() {
		if (onlyAir && !justFound) {
			onlyAir = false;
			ask(lastX, lastY, lastZ);
			flows = game.shouldScheduleFluidUpdate();
		}
		justFound = false;
		return flows;
	}
}
