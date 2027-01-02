package dev.pneumono.client.start;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** All kinds of wall have the same 324 shapes. The game puts them together from their parts for each kind again, which takes longer than the rest of its blocks. */
public final class WallShapes {
	private static final List<EnumProperty<WallSide>> SIDES = List.of(BlockStateProperties.NORTH_WALL, BlockStateProperties.EAST_WALL, BlockStateProperties.SOUTH_WALL, BlockStateProperties.WEST_WALL);
	private static final Map<List<Float>, VoxelShape[]> KNOWN = new ConcurrentHashMap<>();

	private WallShapes() {}

	/** Does the work only for the first wall with these sizes. */
	public static Function<BlockState, VoxelShape> share(float post, float side, Function<BlockState, VoxelShape> normal) {
		VoxelShape[] known = KNOWN.computeIfAbsent(List.of(post, side), sizes -> new VoxelShape[2 * 3 * 3 * 3 * 3]);
		return state -> {
			int number = state.getValue(BlockStateProperties.UP) ? 1 : 0;
			for (EnumProperty<WallSide> direction : SIDES) number = number * 3 + state.getValue(direction).ordinal();
			if (known[number] == null) known[number] = normal.apply(state);
			return known[number];
		};
	}
}
