package dev.pneumono.client.platform;

import dev.pneumono.client.early.Buildings;
import dev.pneumono.core.ColumnFormula;
import dev.pneumono.core.Places;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Fills a new chunk with rock, water, lava and ore veins. The game goes through all blocks for that, and for each of them it moves on every number of the formula, looks for the right cube of the chunk, counts
 * the block and looks if the land got higher. Here, a box that has only one kind of block is filled in one go, and all blocks of the chunk are put in at the end. Only what is asked for gets worked out.
 *
 * <p>The blocks come in the same order as in the game, and so do those that get another look later because water may flow.
 */
public final class GroundBuilder {
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	/** Below this, the game never puts one of its big ore veins into the rock. */
	private static final double VEIN = 0.4F;

	/** What this needs from the game's own object for a chunk. */
	public interface Boxes {
		@Nullable GroundBuilder pneumono$builder(ChunkAccess chunk, BlockState rock);

		/** Goes to another box, with all numbers for its corners. */
		void pneumono$select(int layer, int z);

		/** Goes to a block of that box, for the parts that only the game can work out. */
		void pneumono$select(int x, int y, int z);

		/** Something went wrong, so the game has to start with this chunk again. */
		void pneumono$startOver(RuntimeException reason);
	}

	/** A cube of 16x16x16 blocks that gets all of them at once. */
	public interface Cube {
		int SIZE = 16 * 16 * 16;

		/** @param blocks a number of the list for each block. The one with 0 is air. */
		void pneumono$fill(byte[] blocks, List<BlockState> kinds);
	}

	/** The rules for the big ore veins. */
	public record Veins(NoiseChunk.BlockStateFiller rule, DensityFunction where) {}

	private final NoiseChunk game;
	private final ChunkAccess chunk;
	private final Ground ground;
	private final Aquifer water;
	private final @Nullable CaveWater caves;
	private final @Nullable Veins veins;
	private final Buildings buildings;
	private final List<? extends Ground.Corners> corners;
	/** The ones that say where ore veins are. */
	private final Ground.Corners[] oreCorners;
	private final ColumnFormula rock;
	private final ColumnFormula.Column box;
	private final Places all;
	private final double[] numbers, more, where;
	private final Heightmap floor, surface;
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private final int width, height, bottom, layers, left, front, lowest;
	private final List<BlockState> kinds = new ArrayList<>(List.of(AIR));
	private final BlockState stone;
	private final byte stoneKind;
	private final byte[][] cubes;
	private int boxX, boxY, boxZ;
	/** The columns of the boxes above each other where the land may still get higher. */
	private long open;

	public GroundBuilder(NoiseChunk game, ChunkAccess chunk, Ground ground, GroundColumns formula, DensityFunction[] parts, List<? extends Ground.Corners> corners, @Nullable Veins veins, Buildings buildings,
			BlockState stone, int width, int height, int bottom, int layers) {
		this.game = game;
		this.chunk = chunk;
		this.ground = ground;
		this.veins = veins;
		this.corners = corners;
		this.buildings = buildings;
		this.stone = stone;
		this.width = width;
		this.height = height;
		this.bottom = bottom;
		this.layers = layers;
		water = game.aquifer();
		caves = water instanceof CaveWater known ? known : null;
		left = chunk.getPos().getMinBlockX();
		front = chunk.getPos().getMinBlockZ();
		lowest = chunk.getMinY();
		stoneKind = kind(stone);
		cubes = new byte[chunk.getSectionsCount()][];
		floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		int size = width * width * height;
		numbers = new double[size];
		more = new double[size];
		where = new double[size];
		all = Places.all(size);
		rock = formula.box();
		box = formula.box(size, (place, number, which, numbers) -> {
			int corner = formula.corner(number);
			if (corner >= 0) corners.get(corner).pneumono$mixBox(more, width, height);
			for (int s = 0; s < which.spans(); s++) {
				if (corner >= 0) System.arraycopy(more, which.from(s), numbers, which.from(s), which.to(s) - which.from(s));
				else for (int i = which.from(s); i < which.to(s); i++) numbers[i] = parts[number].compute(at(i));
			}
		});
		oreCorners = formula.oreCorners().stream().map(corners::get).toArray(Ground.Corners[]::new);
	}

	private DensityFunction.FunctionContext at(int place) {
		return new DensityFunction.SinglePointContext(boxX + place / width % width, boxY + height - 1 - place / width / width, boxZ + place % width);
	}

	public void build() {
		double last = (width - 1.0) / width;
		game.initializeForFirstCellX();
		for (int x = 0; x < 16 / width; x++) {
			boxX = left + x * width;
			game.advanceCellX(x);
			for (int z = 0; z < 16 / width; z++) {
				boxZ = front + z * width;
				open = -1L >>> 64 - width * width;
				for (int layer = layers - 1; layer >= 0; layer--) {
					boxY = (bottom + layer) * height;
					((Boxes) game).pneumono$select(layer, z);
					fillBox();
				}
			}
			// A pack may mix numbers that are mixed themselves. There, the game takes the last ones from the boxes before.
			for (Ground.Corners one : corners) one.pneumono$mix(last, 0, last);
			game.swapSlices();
		}
		game.stopInterpolation();
		for (int n = 0; n < cubes.length; n++) if (cubes[n] != null) ((Cube) chunk.getSection(n)).pneumono$fill(cubes[n], kinds);
	}

	private void fillBox() {
		Ground.Inside inside = ground.inside(boxX, boxY, boxZ, width, height);
		switch (inside) {
			case ROCK -> {
				if (caves != null) caves.nothingFlows();
				for (int y = height - 1; y >= 0; y--) fillLayer(boxY + y, stone, stoneKind);
			}
			case AIR -> {
				for (int y = height - 1; y >= 0; y--) {
					BlockState state = water.computeSubstance(new DensityFunction.SinglePointContext(boxX, boxY + y, boxZ), -1);
					fillLayer(boxY + y, state, kind(state));
				}
			}
			default -> fillBlocks(inside);
		}
	}

	private void fillLayer(int y, BlockState state, byte kind) {
		if (kind == 0) return;
		byte[] blocks = blocks(y);
		int start = (y & 15) << 8 | boxX & 15;
		for (int z = 0; z < width; z++) Arrays.fill(blocks, start + ((boxZ & 15) + z << 4), start + ((boxZ & 15) + z << 4) + width, kind);
		if (open != 0) for (int n = 0; n < width * width; n++) raise(n, y, state);
	}

	private byte[] blocks(int y) {
		int n = y - lowest >> 4;
		return cubes[n] != null ? cubes[n] : (cubes[n] = new byte[Cube.SIZE]);
	}

	/** Goes through the blocks one by one. */
	private void fillBlocks(Ground.Inside inside) {
		boolean mixed = inside == Ground.Inside.MIXED, known = mixed;
		// The walls between different water levels are rock too
		boolean ore = inside == Ground.Inside.ROCK_AND_ORE || ground.mayHaveOre();
		boolean clear = ore && veins.where() instanceof Ground.Corners;
		if (mixed) workOut();
		if (clear) ((Ground.Corners) veins.where()).pneumono$mixBlocks(where, width, height);
		for (int i = 0, inY = height - 1; inY >= 0; inY--) {
			int y = boxY + inY;
			byte[] blocks = null;
			for (int column = 0; column < width * width; column++, i++) {
				int inX = column / width, inZ = column % width;
				BlockState state = null;
				if (inside == Ground.Inside.GAP || mixed && !(numbers[i] > 0)) {
					boolean flows = false;
					if (caves != null) state = caves.find(boxX + inX, y, boxZ + inZ);
					if (state == null) {
						if (!known) workOut();
						known = true;
						((Boxes) game).pneumono$select(inX, inY, inZ);
						state = caves != null ? caves.askGame(game, numbers[i]) : water.computeSubstance(game, numbers[i]);
						flows = water.shouldScheduleFluidUpdate();
					}
					if (state == AIR) continue;
					if (flows && state != null && !state.getFluidState().isEmpty()) chunk.markPosForPostprocessing(pos.set(boxX + inX, y, boxZ + inZ));
				}
				byte kind = stoneKind;
				if (state == null && ore && !(clear && Math.abs(where[i]) < VEIN)) {
					for (Ground.Corners one : oreCorners) one.pneumono$mix((double) inX / width, (double) inY / height, (double) inZ / width);
					((Boxes) game).pneumono$select(inX, inY, inZ);
					state = veins.rule().calculate(game);
				}
				if (state == null) state = stone;
				else kind = kind(state);
				if (kind == 0) continue;
				if (blocks == null) blocks = blocks(y);
				blocks[((y & 15) << 4 | boxZ + inZ & 15) << 4 | boxX + inX & 15] = kind;
				if (open != 0) raise(column, y, state);
			}
		}
		if (caves != null && (inside == Ground.Inside.ROCK_AND_ORE || mixed && numbers[numbers.length - 1] > 0)) caves.nothingFlows();
	}

	/** Works out where there is rock. */
	private void workOut() {
		box.moveTo(boxX, boxZ);
		rock.fill(box, all, numbers);
		if (!buildings.reach(boxX, boxY, boxZ, boxX + width - 1, boxY + height - 1, boxZ + width - 1)) return;
		GroundAtBuildings.add(buildings, more, boxX, boxY, boxZ, width, height);
		for (int i = 0; i < numbers.length; i++) numbers[i] += more[i];
	}

	private byte kind(BlockState state) {
		int kind = 0;
		while (kind < kinds.size() && kinds.get(kind) != state) kind++;
		if (kind == kinds.size()) kinds.add(state);
		return (byte) kind;
	}

	/** Remembers how high the land is. Going down, a column is done as soon as both height maps have found something. */
	private void raise(int column, int y, BlockState state) {
		if ((open >>> column & 1) == 0) return;
		int x = boxX + column / width & 15, z = boxZ + column % width & 15;
		floor.update(x, y, z, state);
		surface.update(x, y, z, state);
		if (floor.getFirstAvailable(x, z) > y && surface.getFirstAvailable(x, z) > y) open &= ~(1L << column);
	}

	/** Whether this can take the place of the game's own way. */
	public static boolean fits(ChunkAccess chunk, int width) {
		return width <= 8 && chunk.getHeightAccessorForGeneration() == chunk && !SharedConstants.debugVoidTerrain(chunk.getPos()) && !SharedConstants.DEBUG_DISABLE_SURFACE;
	}
}
