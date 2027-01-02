package dev.pneumono.client.world;

import dev.pneumono.client.Modules;
import dev.pneumono.core.PlaceMemory;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.redstone.Redstone;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * When the power of one redstone wire changes, the game tells 42 blocks, most of them several times. Each one asks all blocks around
 * it again for their power, although next to nothing has changed since the last time. A wire of 15 blocks that is switched off takes
 * about 5000 such questions.
 *
 * <p>This remembers the answers during one chain of updates, and forgets each one as soon as a block changes that it depends on. All
 * updates still happen, in the same order as in the game and with the same result, because contraptions depend on that order.
 */
public final class SignalMemory {
	private static final int ROOM = 12;
	/** What a block's power can depend on is never further away than this many steps, as long as only the power of wires changes. */
	private static final int REACH = 2;
	private static final long[] NEAR = near();

	/** For tests: works out every answer again, and complains if the remembered one is wrong. */
	public static volatile boolean check;
	/** For tests: how many answers were remembered. */
	public static volatile long remembered;

	private final PlaceMemory powered = new PlaceMemory(ROOM), wirePower = new PlaceMemory(ROOM);
	/** These two do not depend on the power of any wire. */
	private final PlaceMemory blockPower = new PlaceMemory(ROOM), wireSides = new PlaceMemory(ROOM);
	private boolean active;

	public interface Has {
		SignalMemory pneumono$signals();
	}

	/** A chain of updates starts. Between two chains anything can change, so nothing is kept. */
	public boolean start() {
		if (active || !Modules.FAST_WORLDS.on() || !OnlyTheGame.REDSTONE) return false;
		forgetAll();
		return active = true;
	}

	public void end() {
		active = false;
	}

	/** Whether the mods that are loaded leave redstone to the game. */
	public static boolean isPossible() {
		return OnlyTheGame.REDSTONE;
	}

	/** Whether any block next to this one powers it. */
	public boolean isPowered(BlockPos pos, BooleanSupplier game) {
		return answer(powered, pos, () -> game.getAsBoolean() ? 1 : 0) == 1;
	}

	/**
	 * How much power the wire at this place should have. Other wires change all the time, so what it gets from all other blocks is
	 * remembered on its own.
	 */
	public int wirePower(BlockPos pos, IntSupplier fromBlocks, IntSupplier fromWires) {
		return answer(wirePower, pos, () -> {
			int blocks = answer(blockPower, pos, fromBlocks);
			return blocks == Redstone.SIGNAL_MAX ? blocks : Math.max(blocks, fromWires.getAsInt());
		});
	}

	/** The wire at this place, connected to everything that it leads to. How much power it has there is not kept up to date. */
	public BlockState wireSides(BlockPos pos, Supplier<BlockState> game) {
		return active ? Block.stateById(answer(wireSides, pos, () -> Block.getId(withoutPower(game.get())))) : game.get();
	}

	private static BlockState withoutPower(BlockState wire) {
		return wire.setValue(BlockStateProperties.POWER, 0);
	}

	public boolean isActive() {
		return active;
	}

	private int answer(PlaceMemory memory, BlockPos pos, IntSupplier game) {
		if (!active) return game.getAsInt();
		long place = pos.asLong();
		int known = memory.get(place);
		if (known == PlaceMemory.UNKNOWN) {
			known = game.getAsInt();
			memory.put(place, known);
		} else if (check) {
			remembered++;
			int now = game.getAsInt();
			if (now != known) throw new AssertionError("remembered " + known + " for " + pos.toShortString() + ", but now it is " + now);
		}
		return known;
	}

	/** A block has changed. This has to be called before anything else can ask about it. */
	public void changed(BlockPos pos, BlockState before, BlockState after) {
		if (!active || before == after) return;
		if (before.getBlock() == Blocks.REDSTONE_WIRE && after.getBlock() == Blocks.REDSTONE_WIRE && withoutPower(before) == withoutPower(after)) {
			for (long step : NEAR) {
				long place = BlockPos.offset(pos.asLong(), BlockPos.getX(step), BlockPos.getY(step), BlockPos.getZ(step));
				powered.forget(place);
				wirePower.forget(place);
			}
		} else if (!(before.getBlock() instanceof RedstoneLampBlock && before.getBlock() == after.getBlock())) {
			// A lamp that goes on or off changes nothing for the blocks around it. Everything else might.
			forgetAll();
		}
	}

	private void forgetAll() {
		powered.forgetAll();
		wirePower.forgetAll();
		blockPower.forgetAll();
		wireSides.forgetAll();
	}

	private static long[] near() {
		return BlockPos.betweenClosedStream(-REACH, -REACH, -REACH, REACH, REACH, REACH).filter(pos -> pos.distManhattan(BlockPos.ZERO) <= REACH).mapToLong(BlockPos::asLong).toArray();
	}

	/** Blocks from other mods can look at anything they like, and some mods bring a redstone of their own. */
	private static final class OnlyTheGame {
		static final boolean REDSTONE = Stream.of("alternate-current", "carpet", "moonrise", "redstonetweaks").noneMatch(FabricLoader.getInstance()::isModLoaded)
				&& BuiltInRegistries.BLOCK.keySet().stream().allMatch(key -> key.getNamespace().equals(Identifier.DEFAULT_NAMESPACE));
	}
}
