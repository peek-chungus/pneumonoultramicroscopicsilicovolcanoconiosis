package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.early.Buildings;
import dev.pneumono.client.platform.CaveWater;
import dev.pneumono.client.platform.Ground;
import dev.pneumono.client.platform.GroundAtBuildings;
import dev.pneumono.client.platform.GroundBuilder;
import dev.pneumono.client.platform.GroundColumns;
import dev.pneumono.client.platform.GroundRecipe;
import dev.pneumono.client.platform.LandHeights;
import dev.pneumono.core.ColumnFormula;
import dev.pneumono.core.HeightMemory;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Works out the ground of one chunk, box by box. */
@Mixin(NoiseChunk.class)
abstract class NoiseChunkMixin implements Ground.Layers, Ground.Box, GroundRecipe.Chunk, GroundBuilder.Boxes {
	@Shadow @Final List<NoiseChunk.NoiseInterpolator> interpolators;
	@Shadow @Final List<?> cellCaches;
	@Shadow @Final private Aquifer aquifer;
	@Shadow @Final private Blender blender;
	@Shadow @Final private DensityFunctions.BeardifierOrMarker beardifier;
	@Shadow @Final @Mutable private NoiseChunk.BlockStateFiller blockStateRule;
	@Shadow @Final int cellWidth;
	@Shadow @Final int cellHeight;
	@Shadow @Final int cellCountXZ;
	@Shadow @Final @Mutable int cellCountY;
	@Shadow @Final int cellNoiseMinY;
	@Shadow @Final private int firstCellX;
	@Shadow @Final private int firstCellZ;
	@Shadow private int cellStartBlockX;
	@Shadow int cellStartBlockY;
	@Shadow private int cellStartBlockZ;
	@Shadow private int inCellX;
	@Shadow private int inCellY;
	@Shadow private int inCellZ;
	@Shadow private long interpolationCounter;
	@Shadow private long arrayInterpolationCounter;
	@Shadow private boolean interpolating;
	@Shadow @Final private DensityFunction.ContextProvider sliceFillingContextProvider;

	/** What the formula was made from, how, and the result. */
	@Unique private @Nullable NoiseRouter pneumono$plan;
	@Unique private GroundRecipe pneumono$recipe;
	@Unique private GroundRecipe.Made pneumono$made;
	@Unique private @Nullable GroundColumns pneumono$columns;
	@Unique private ColumnFormula.Column pneumono$column;
	@Unique private @Nullable HeightMemory pneumono$heights;
	@Unique private GroundBuilder.@Nullable Veins pneumono$veins;
	@Unique private @Nullable Ground pneumono$ground;
	@Unique private NoiseChunk.BlockStateFiller pneumono$game;
	/** The answer is the same for all blocks of the box. */
	@Unique private boolean pneumono$clear;

	@Shadow
	private DensityFunction wrapNew(DensityFunction part) {
		throw new AssertionError();
	}

	@Override
	public DensityFunction pneumono$own(DensityFunction part) {
		return wrapNew(part);
	}

	@WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
	private NoiseRouter pneumono$takeTheRecipe(NoiseRouter plan, DensityFunction.Visitor visitor, Operation<NoiseRouter> game, @Local(argsOnly = true) RandomState random) {
		GroundRecipe recipe = GroundRecipe.of(random, blender);
		if (recipe == null) return game.call(plan, visitor);
		try {
			pneumono$made = recipe.make(this);
		} catch (RuntimeException e) {
			recipe.leaveToTheGame(e);
			interpolators.clear();
			cellCaches.clear();
			return game.call(plan, visitor);
		}
		pneumono$plan = plan;
		pneumono$recipe = recipe;
		return pneumono$made.formula();
	}

	/** The game goes through all of the formula again to get the buildings in. */
	@WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"))
	private DensityFunction pneumono$addBuildings(DensityFunction rock, DensityFunction.Visitor visitor, Operation<DensityFunction> game) {
		return pneumono$plan == null ? game.call(rock, visitor) : wrapNew(DensityFunctions.cacheAllInCell(DensityFunctions.add(pneumono$made.formula().finalDensity(), beardifier)));
	}

	/** The climate comes from parts of the same formula. The game's code still has to run, because Fabric adds the seed for the biomes of the End there. */
	@ModifyVariable(method = "cachedClimateSampler", at = @At("HEAD"), argsOnly = true)
	private NoiseRouter pneumono$sameClimate(NoiseRouter plan) {
		return pneumono$plan != null && plan == pneumono$plan ? pneumono$made.formula() : plan;
	}

	@WrapOperation(method = "cachedClimateSampler", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"))
	private DensityFunction pneumono$isMadeAlready(DensityFunction part, DensityFunction.Visitor visitor, Operation<DensityFunction> game, @Local(argsOnly = true) NoiseRouter formula) {
		return pneumono$plan != null && formula == pneumono$made.formula() ? part : game.call(part, visitor);
	}

	@ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;preliminarySurfaceLevel()Lnet/minecraft/world/level/levelgen/DensityFunction;"))
	private DensityFunction pneumono$findMemory(DensityFunction heights, @Local(argsOnly = true) RandomState random) {
		pneumono$heights = blender.isEmpty() ? LandHeights.of(random) : null;
		return heights;
	}

	/** How high the land will be. The chunks around need to know that too. */
	@WrapMethod(method = "computePreliminarySurfaceLevel")
	private int pneumono$rememberHeight(long column, Operation<Integer> game) {
		if (pneumono$heights == null) return game.call(column);
		int x = ColumnPos.getX(column) >> 2, z = ColumnPos.getZ(column) >> 2, known = pneumono$heights.get(x, z);
		if (known != HeightMemory.UNKNOWN) return known;
		int height = game.call(column);
		pneumono$heights.put(x, z, height);
		return height;
	}

	@ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer;create(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/levelgen/NoiseRouter;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;IILnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"))
	private Aquifer pneumono$findDryCaves(Aquifer water) {
		return CaveWater.of(water);
	}

	/** The next one who asks for water digs caves. */
	@Inject(method = "stopInterpolation", at = @At("HEAD"))
	private void pneumono$isFilled(CallbackInfo info) {
		if (aquifer instanceof CaveWater caves) caves.filled();
	}

	@WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/OreVeinifier;create(Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;)Lnet/minecraft/world/level/levelgen/NoiseChunk$BlockStateFiller;"))
	private NoiseChunk.BlockStateFiller pneumono$rememberVeins(DensityFunction where, DensityFunction ridges, DensityFunction gaps, PositionalRandomFactory random, Operation<NoiseChunk.BlockStateFiller> game) {
		pneumono$veins = new GroundBuilder.Veins(game.call(where, ridges, gaps, random), where);
		return pneumono$veins.rule();
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void pneumono$leaveOutTheSky(CallbackInfo info) {
		pneumono$game = blockStateRule;
		try {
			if (pneumono$plan != null) {
				pneumono$columns = pneumono$recipe.columns(cellNoiseMinY, cellHeight, cellCountY);
				pneumono$column = pneumono$columns.column(pneumono$made.parts());
			}
			if (cellCaches.size() != 1) return;
			DensityFunction rock = ((DensityFunctions.MarkerOrMarked) cellCaches.getFirst()).wrapped();
			Ground ground = Ground.of(rock, pneumono$veins == null ? null : pneumono$veins.where(), aquifer, !blender.isEmpty());
			if (ground == null) return;
			int layers = ground.layersWithoutSky(rock, firstCellX * cellWidth, firstCellZ * cellWidth, cellCountXZ * cellWidth, cellNoiseMinY, cellHeight, cellCountY);
			for (NoiseChunk.NoiseInterpolator corners : interpolators) ((Ground.Corners) corners).pneumono$makeRoom(layers, cellCountXZ);
			cellCountY = layers;
			pneumono$ground = ground;
		} catch (RuntimeException e) {
			pneumono$leaveToTheGame(e);
		}
	}

	@Override
	public int pneumono$layers() {
		return cellCountY;
	}

	@Override
	public void pneumono$add(Buildings buildings, double[] numbers) {
		GroundAtBuildings.add(buildings, numbers, cellStartBlockX, cellStartBlockY, cellStartBlockZ, cellWidth, cellHeight);
	}

	@Unique
	private void pneumono$leaveToTheGame(RuntimeException reason) {
		if (pneumono$recipe != null) pneumono$recipe.leaveToTheGame(reason);
		else GroundRecipe.tell(reason);
		pneumono$columns = null;
	}

	@Override
	public void pneumono$startOver(RuntimeException reason) {
		pneumono$leaveToTheGame(reason);
		interpolating = false;
	}

	@WrapMethod(method = "fillSlice")
	private void pneumono$workOutCorners(boolean left, int box, Operation<Void> game) {
		if (pneumono$columns != null) {
			try {
				pneumono$fillColumns(left, box);
				return;
			} catch (RuntimeException e) {
				pneumono$leaveToTheGame(e);
			}
		}
		game.call(left, box);
	}

	@Unique
	private void pneumono$fillColumns(boolean left, int box) {
		cellStartBlockX = box * cellWidth;
		inCellX = 0;
		for (int z = 0; z <= cellCountXZ; z++) {
			cellStartBlockZ = (firstCellZ + z) * cellWidth;
			inCellZ = 0;
			arrayInterpolationCounter++;
			pneumono$column.moveTo(cellStartBlockX, cellStartBlockZ);
			for (int n = 0; n < interpolators.size(); n++) {
				NoiseChunk.NoiseInterpolator corners = interpolators.get(n);
				double[] numbers = ((Ground.Corners) corners).pneumono$column(left, z);
				if (!pneumono$columns.fill(n, pneumono$column, numbers)) corners.fillArray(numbers, sliceFillingContextProvider);
			}
		}
		// The game counts every number it works out, and takes the ones of the box before if nothing was counted since
		interpolationCounter++;
		arrayInterpolationCounter++;
	}

	@Override
	public @Nullable GroundBuilder pneumono$builder(ChunkAccess chunk, BlockState rock) {
		if (pneumono$columns == null || pneumono$columns.box() == null || pneumono$ground == null || !(beardifier instanceof Buildings.Keeper around) || !GroundBuilder.fits(chunk, cellWidth)) return null;
		List<Ground.Corners> corners = interpolators.stream().map(Ground.Corners.class::cast).toList();
		return new GroundBuilder((NoiseChunk) (Object) this, chunk, pneumono$ground, pneumono$columns, pneumono$made.parts(), corners, pneumono$veins, around.pneumono$buildings(), rock, cellWidth, cellHeight, cellNoiseMinY, cellCountY);
	}

	@Override
	public void pneumono$select(int layer, int z) {
		for (NoiseChunk.NoiseInterpolator corners : interpolators) ((Ground.Corners) corners).pneumono$select(layer, z);
		cellStartBlockY = (layer + cellNoiseMinY) * cellHeight;
		cellStartBlockZ = (firstCellZ + z) * cellWidth;
	}

	@Override
	public void pneumono$select(int x, int y, int z) {
		inCellX = x;
		inCellY = y;
		inCellZ = z;
		interpolationCounter++;
	}

	/** Outside of normal chunks, the game also asks for the layers in the sky, to find out where the ground starts. */
	@Inject(method = "selectCellYZ", at = @At("HEAD"), cancellable = true)
	private void pneumono$sky(int layer, int z, CallbackInfo info) {
		if (layer < cellCountY || pneumono$ground == null) return;
		cellStartBlockY = (layer + cellNoiseMinY) * cellHeight;
		cellStartBlockZ = (firstCellZ + z) * cellWidth;
		pneumono$clear = true;
		blockStateRule = pneumono$ground.air();
		info.cancel();
	}

	@WrapOperation(method = "selectCellYZ", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;fillArray([DLnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;)V"))
	private void pneumono$lookAtTheBox(DensityFunction rock, double[] values, DensityFunction.ContextProvider blocks, Operation<Void> game) {
		NoiseChunk.BlockStateFiller answer = pneumono$ground == null ? null : pneumono$ground.look(cellStartBlockX, cellStartBlockY, cellStartBlockZ, cellWidth, cellHeight);
		pneumono$clear = answer != null;
		blockStateRule = pneumono$clear ? answer : pneumono$game;
		if (!pneumono$clear) game.call(rock, values, blocks);
	}

	/** A pack may mix numbers that are mixed themselves. There, the game takes the last ones from the boxes before. */
	@Inject(method = "advanceCellX", at = @At("HEAD"))
	private void pneumono$leaveTheLastNumbers(int x, CallbackInfo info) {
		if (!pneumono$clear) return;
		double last = (cellWidth - 1.0) / cellWidth;
		for (NoiseChunk.NoiseInterpolator corners : interpolators) ((Ground.Corners) corners).pneumono$mix(last, 0, last);
	}

	@ModifyExpressionValue(method = {"updateForY", "updateForX", "updateForZ"}, at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;interpolators:Ljava/util/List;"))
	private List<NoiseChunk.NoiseInterpolator> pneumono$nothingToMix(List<NoiseChunk.NoiseInterpolator> game) {
		return pneumono$clear ? List.of() : game;
	}
}
