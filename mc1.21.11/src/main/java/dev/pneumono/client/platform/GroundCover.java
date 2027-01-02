package dev.pneumono.client.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.pneumono.client.Modules;
import dev.pneumono.client.early.NewSection;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.client.mixin.SurfaceSystemAccess;
import dev.pneumono.core.Cover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Reads the game's list of rules for grass, sand, deepslate and so on, and asks only those that matter: see {@link Cover}. */
public final class GroundCover {
	/** Stands for all biomes that no rule asks for. */
	private static final Object OTHER_BIOME = new Object();
	/** A mix of biomes takes a few kilobytes, and there are not many different ones. */
	private static final int MOST_MIXES = 1000;

	/** Where the rules of a dimension are kept. */
	public interface Keeper {
		GroundCover pneumono$cover();

		void pneumono$keep(GroundCover cover);
	}

	private final SurfaceRules.RuleSource source;
	private final SurfaceSystem system;
	private final SurfaceSystemAccess access;
	private final RandomState random;
	private final WorldGenerationContext heights;
	private final int lowest, highest;
	private final BlockState stone;
	private final List<NormalNoise> noises = new ArrayList<>();
	private final List<PositionalRandomFactory> chances = new ArrayList<>();
	private final Set<Object> namedBiomes = new HashSet<>();
	private final Cover.Rule<BlockState> rules;
	private final boolean hasSurface;
	private final Cover<BlockState> everywhere;
	private final Map<Set<Object>, Cover<BlockState>> covers = new ConcurrentHashMap<>();

	private GroundCover(SurfaceSystem system, RandomState random, WorldGenerationContext heights, SurfaceRules.RuleSource source, ChunkAccess chunk) {
		this.source = source;
		this.system = system;
		this.random = random;
		this.heights = heights;
		access = (SurfaceSystemAccess) system;
		stone = access.pneumono$rock();
		// The land may start higher and end lower than the world
		lowest = chunk.getMinY();
		highest = chunk.getMaxY();
		// The game keeps its rules to itself, but it can write them down like in a data pack
		rules = rule(SurfaceRules.RuleSource.CODEC.encodeStart(JsonOps.INSTANCE, source).getOrThrow());
		hasSurface = Cover.hasSurface(rules);
		Set<Object> biomes = new HashSet<>(namedBiomes);
		biomes.add(OTHER_BIOME);
		everywhere = new Cover<>(rules, biomes, lowest, highest);
		covers.put(biomes, everywhere);
	}

	/** The rules of a dimension, null if the game has to ask them itself. */
	public static GroundCover of(SurfaceSystem system, RandomState random, WorldGenerationContext heights, SurfaceRules.RuleSource rules, ChunkAccess chunk) {
		if (!Modules.FAST_WORLD_LOAD.on() || !OnlyTheGame.MAKES_LAND || chunk.getHeightAccessorForGeneration() != chunk) return null;
		Keeper keeper = (Keeper) system;
		GroundCover cover = keeper.pneumono$cover();
		if (cover == null || cover.source != rules) keeper.pneumono$keep(cover = new GroundCover(system, random, heights, rules, chunk));
		return cover.fits(heights, chunk) ? cover : null;
	}

	private boolean fits(WorldGenerationContext heights, ChunkAccess chunk) {
		return lowest == chunk.getMinY() && highest == chunk.getMaxY() && this.heights.getMinGenY() == heights.getMinGenY() && this.heights.getGenDepth() == heights.getGenDepth();
	}

	private Cover.Rule<BlockState> rule(JsonElement element) {
		JsonObject rule = element.getAsJsonObject();
		return switch (kind(rule)) {
			case "sequence" -> {
				List<Cover.Rule<BlockState>> all = new ArrayList<>();
				for (JsonElement one : rule.getAsJsonArray("sequence")) all.add(rule(one));
				yield Cover.first(all);
			}
			case "condition" -> Cover.when(check(rule.get("if_true")), rule(rule.get("then_run")));
			case "block" -> Cover.block(read(BlockState.CODEC, rule.get("result_state")));
			case "bandlands" -> Cover.other(0, true, y -> true);
			default -> throw new IllegalArgumentException("Unknown: " + rule);
		};
	}

	private Cover.Check check(JsonElement element) {
		JsonObject check = element.getAsJsonObject();
		return switch (kind(check)) {
			case "not" -> Cover.not(check(check.get("invert")));
			case "biome" -> {
				Set<Object> biomes = new HashSet<>(read(ResourceKey.codec(Registries.BIOME).listOf(), check.get("biome_is")));
				namedBiomes.addAll(biomes);
				yield Cover.inBiome(biomes);
			}
			case "noise_threshold" -> Cover.noise(number(noises, random.getOrCreateNoise(read(ResourceKey.codec(Registries.NOISE), check.get("noise")))), check.get("min_threshold").getAsDouble(), check.get("max_threshold").getAsDouble());
			case "vertical_gradient" -> Cover.fading(number(chances, random.getOrCreateRandomFactory(read(Identifier.CODEC, check.get("random_name")))), height(check.get("true_at_and_below")), height(check.get("false_at_and_above")));
			case "y_above" -> Cover.high(height(check.get("anchor")), check.get("surface_depth_multiplier").getAsInt(), check.get("add_stone_depth").getAsBoolean());
			case "water" -> Cover.outOfWater(check.get("offset").getAsInt(), check.get("surface_depth_multiplier").getAsInt(), check.get("add_stone_depth").getAsBoolean());
			case "stone_depth" -> Cover.close(check.get("offset").getAsInt(), check.get("add_surface_depth").getAsBoolean(), check.get("secondary_depth_range").getAsInt(), check.get("surface_type").getAsString().equals("ceiling"));
			case "above_preliminary_surface" -> Cover.NEAR_SURFACE;
			case "hole" -> Cover.BARE;
			case "steep" -> Cover.STEEP;
			case "temperature" -> Cover.COLD;
			default -> throw new IllegalArgumentException("Unknown: " + check);
		};
	}

	private static String kind(JsonObject json) {
		return read(Identifier.CODEC, json.get("type")).getPath();
	}

	private static <T> T read(Codec<T> codec, JsonElement json) {
		return codec.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private int height(JsonElement anchor) {
		return read(VerticalAnchor.CODEC, anchor).resolveY(heights);
	}

	private static <T> int number(List<T> all, T one) {
		int known = all.indexOf(one);
		if (known >= 0) return known;
		all.add(one);
		return all.size() - 1;
	}

	private static Object key(Holder<Biome> biome) {
		return biome instanceof Holder.Reference<Biome> known ? known.key() : OTHER_BIOME;
	}

	/** Covers the ground of a chunk. */
	public void build(BiomeManager biomes, boolean biomesAtZero, ChunkAccess chunk, NoiseChunk noises) {
		new Rock(biomes, biomesAtZero, chunk, noises).build();
	}

	/**
	 * The biome of every block of a chunk. The game takes that of one of the eight closest points, and finding out which one takes long. Nearly everywhere all eight
	 * have the same biome, though.
	 */
	private static final class ChunkBiomes {
		private static final int POINTS = 6, CELLS = POINTS - 1;
		private static final byte SAME = 1, MIXED = 2;

		private final BiomeManager biomes;
		private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		private final int fromX, fromY, fromZ, cellsY;
		private final Holder<Biome>[] points;
		private final byte[] cells;

		@SuppressWarnings("unchecked")
		ChunkBiomes(BiomeManager biomes, ChunkAccess chunk) {
			this.biomes = biomes;
			fromX = chunk.getPos().getMinBlockX() - 2 >> 2;
			fromY = chunk.getMinY() - 2 >> 2;
			fromZ = chunk.getPos().getMinBlockZ() - 2 >> 2;
			cellsY = (chunk.getMaxY() - 1 >> 2) - fromY + 1;
			points = new Holder[POINTS * POINTS * (cellsY + 1)];
			cells = new byte[CELLS * CELLS * cellsY];
		}

		private Holder<Biome> point(int x, int y, int z) {
			int n = (y * POINTS + z) * POINTS + x;
			Holder<Biome> biome = points[n];
			return biome != null ? biome : (points[n] = biomes.getNoiseBiomeAtQuart(fromX + x, fromY + y, fromZ + z));
		}

		Holder<Biome> at(int blockX, int blockY, int blockZ) {
			int x = (blockX - 2 >> 2) - fromX, y = (blockY - 2 >> 2) - fromY, z = (blockZ - 2 >> 2) - fromZ;
			if (y < 0 || y >= cellsY) return biomes.getBiome(pos.set(blockX, blockY, blockZ));
			int n = (y * CELLS + z) * CELLS + x;
			if (cells[n] == 0) cells[n] = isSame(x, y, z) ? SAME : MIXED;
			return cells[n] == SAME ? point(x, y, z) : biomes.getBiome(pos.set(blockX, blockY, blockZ));
		}

		private boolean isSame(int x, int y, int z) {
			Holder<Biome> biome = point(x, y, z);
			for (int n = 1; n < 8; n++) if (point(x + (n & 1), y + (n >> 1 & 1), z + (n >> 2)) != biome) return false;
			return true;
		}

		/** All biomes that the blocks between two heights can have. */
		Set<Holder<Biome>> between(int lowest, int highest) {
			Set<Holder<Biome>> all = new HashSet<>();
			int to = Math.min((highest - 2 >> 2) - fromY + 1, cellsY);
			for (int y = Math.max((lowest - 2 >> 2) - fromY, 0); y <= to; y++) {
				for (int z = 0; z < POINTS; z++) for (int x = 0; x < POINTS; x++) all.add(point(x, y, z));
			}
			return all;
		}
	}

	/** The rock of one chunk, column by column from the top. */
	private final class Rock extends Cover.Rock<BlockState> implements BlockColumn {
		private final boolean biomesAtZero;
		private final ChunkAccess chunk;
		private final NoiseChunk noiseChunk;
		private final ChunkBiomes biomes;
		private final LevelChunkSection[] sections;
		private final int bottom;
		private final boolean plainStone = isPlain(stone);
		private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		private Cover<BlockState> cover;
		private int x, z;
		/** The columns, counted from 1, for which these numbers were worked out. */
		private int column, extraColumn, steepColumn;
		private final int[] noiseColumns = new int[noises.size()];
		private final double[] noiseHere = new double[noises.size()];
		private double extra;
		private boolean steep;
		private final int[] corners = new int[4];

		Rock(BiomeManager biomes, boolean biomesAtZero, ChunkAccess chunk, NoiseChunk noiseChunk) {
			this.biomesAtZero = biomesAtZero;
			this.chunk = chunk;
			this.noiseChunk = noiseChunk;
			this.biomes = new ChunkBiomes(biomes, chunk);
			sections = chunk.getSections();
			bottom = chunk.getMinY();
		}

		void build() {
			int left = chunk.getPos().getMinBlockX(), front = chunk.getPos().getMinBlockZ();
			int top = bottom, lowestTop = Integer.MAX_VALUE, near = Integer.MAX_VALUE;
			for (int n = 0; n < 4; n++) corners[n] = noiseChunk.preliminarySurfaceLevel(left + (n & 1) * 16, front + (n >> 1) * 16);
			int[] depths = new int[256];
			for (int n = 0; n < 256; n++) {
				depths[n] = access.pneumono$depth(left + (n >> 4), front + (n & 15));
				near = Math.min(near, surface(n >> 4, n & 15, depths[n]));
				int land = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, n >> 4, n & 15) + 1;
				top = Math.max(top, land);
				lowestTop = Math.min(lowestTop, land);
			}
			if (!hasSurface || everywhere.deepAsksForBiomes()) near = bottom;
			Set<Holder<Biome>> around = biomes.between(near, top);
			// The pillars of the badlands come on top, also where the land is far lower than expected
			if (biomesAtZero || biomes.between(lowestTop, top).stream().anyMatch(biome -> biome.is(Biomes.ERODED_BADLANDS))) around = biomes.between(near, chunk.getMaxY());
			cover = of(around);
			for (int n = 0; n < 256; n++) {
				x = left + (n >> 4);
				z = front + (n & 15);
				depth = depths[n];
				surface = hasSurface ? surface(n >> 4, n & 15, depth) : Integer.MIN_VALUE;
				column();
			}
		}

		private Cover<BlockState> of(Set<Holder<Biome>> biomes) {
			Set<Object> mix = new HashSet<>();
			for (Holder<Biome> biome : biomes) mix.add(namedBiomes.contains(key(biome)) ? key(biome) : OTHER_BIOME);
			if (covers.size() > MOST_MIXES) covers.clear();
			return covers.computeIfAbsent(mix, some -> new Cover<>(rules, some, lowest, highest));
		}

		/** The game looks for grass and the like only from a bit below the height that it expects the land to have. */
		private int surface(int inX, int inZ, int depth) {
			return Mth.floor(Mth.lerp2(inX / 16F, inZ / 16F, corners[0], corners[1], corners[2], corners[3])) + depth - 8;
		}

		private void column() {
			column++;
			int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15) + 1;
			Holder<Biome> biome = biomes.at(x, biomesAtZero ? 0 : top, z);
			if (biome.is(Biomes.ERODED_BADLANDS)) access.pneumono$pillar(this, x, z, top, chunk);
			cover.start(this);
			y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
			above = 0;
			water = Cover.DRY;
			int looksDown = looksDown();
			for (int near = cover.deepLooksAround() ? bottom : Math.max(surface, bottom); y >= near; y--) {
				BlockState state = getBlock(y);
				if (state.isAir()) {
					above = 0;
					water = Cover.DRY;
				} else if (!state.getFluidState().isEmpty()) {
					if (water == Cover.DRY) water = y + 1;
				} else {
					above++;
					if (state != stone) continue;
					below = 1;
					while (below <= looksDown && y - below >= bottom && isRock(getBlock(y - below))) below++;
					BlockState block = cover.ask(this);
					if (block != null) replace(block);
				}
			}
			for (; y >= bottom; y--) {
				if (cover.deep(y) == null || getBlock(y) != stone) continue;
				BlockState block = cover.ask(this);
				if (block != null) replace(block);
			}
			if (biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN)) access.pneumono$iceberg(surface(x & 15, z & 15, depth), biome.value(), this, pos, x, z, top);
		}

		private static boolean isRock(BlockState state) {
			return !state.isAir() && state.getFluidState().isEmpty();
		}

		/** Such a block in the place of another one doesn't change the height of the land. */
		private static boolean isPlain(BlockState state) {
			return isRock(state) && state.blocksMotion();
		}

		private void replace(BlockState block) {
			if (plainStone && isPlain(block)) ((NewSection) sections[y - bottom >> 4]).pneumono$put(x & 15, y & 15, z & 15, block);
			else setBlock(y, block);
		}

		@Override
		public BlockState getBlock(int y) {
			return y < bottom || y - bottom >> 4 >= sections.length ? chunk.getBlockState(pos.set(x, y, z)) : sections[y - bottom >> 4].getBlockState(x & 15, y & 15, z & 15);
		}

		@Override
		public void setBlock(int y, BlockState block) {
			if (!chunk.isInsideBuildHeight(y)) return;
			chunk.setBlockState(pos.set(x, y, z), block);
			if (!block.getFluidState().isEmpty()) chunk.markPosForPostprocessing(pos);
		}

		@Override
		protected double noise(int number) {
			if (noiseColumns[number] != column) {
				noiseColumns[number] = column;
				noiseHere[number] = noises.get(number).getValue(x, 0, z);
			}
			return noiseHere[number];
		}

		@Override
		protected double extraDepth() {
			if (extraColumn != column) {
				extraColumn = column;
				extra = access.pneumono$extraDepth(x, z);
			}
			return extra;
		}

		@Override
		protected double chance(int number) {
			return chances.get(number).at(x, y, z).nextFloat();
		}

		@Override
		protected Object biome() {
			return key(biomes.at(x, y, z));
		}

		@Override
		protected boolean isSteep() {
			if (steepColumn != column) {
				steepColumn = column;
				int inX = x & 15, inZ = z & 15;
				steep = height(inX, Math.min(inZ + 1, 15)) >= height(inX, Math.max(inZ - 1, 0)) + 4 || height(Math.max(inX - 1, 0), inZ) >= height(Math.min(inX + 1, 15), inZ) + 4;
			}
			return steep;
		}

		private int height(int inX, int inZ) {
			return chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, inX, inZ);
		}

		@Override
		protected boolean isCold() {
			return biomes.at(x, y, z).value().coldEnoughToSnow(pos.set(x, y, z), system.getSeaLevel());
		}

		@Override
		protected BlockState other(int number) {
			return access.pneumono$band(x, y, z);
		}
	}
}
