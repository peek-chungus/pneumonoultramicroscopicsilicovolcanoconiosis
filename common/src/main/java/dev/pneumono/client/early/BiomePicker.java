package dev.pneumono.client.early;

import com.mojang.datafixers.util.Pair;
import dev.pneumono.client.Modules;
import dev.pneumono.client.mixin.MultiNoiseBiomeSourceAccess;
import dev.pneumono.core.Nearest;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * For every 4x4x4 blocks of a chunk the game looks for the biome whose climate fits best, in a list of thousands. This finds the biomes
 * of a whole chunk at once: most of the list is out of question for all of it, and in a column of blocks only the depth changes.
 */
public final class BiomePicker {
	/** Every list keeps its own. */
	public interface Keeper {
		BiomePicker pneumono$picker();
	}

	private final Nearest climates;
	private final List<Holder<Biome>> biomes = new ArrayList<>();

	public BiomePicker(List<? extends Pair<Climate.ParameterPoint, ?>> list) {
		Map<Object, Integer> numbers = new IdentityHashMap<>();
		List<Nearest.Box> boxes = new ArrayList<>(list.size());
		for (Pair<Climate.ParameterPoint, ?> entry : list) {
			Climate.ParameterPoint climate = entry.getFirst();
			List<Climate.Parameter> sides = List.of(climate.temperature(), climate.humidity(), climate.continentalness(), climate.erosion(), climate.depth(), climate.weirdness());
			Integer number = numbers.get(entry.getSecond());
			if (number == null) {
				numbers.put(entry.getSecond(), number = biomes.size());
				@SuppressWarnings("unchecked") Holder<Biome> biome = (Holder<Biome>) entry.getSecond();
				biomes.add(biome);
			}
			long handicap = new Climate.Parameter(climate.offset(), climate.offset()).distance(0);
			// On 26.4.1, a climate that goes up to a number does not reach that number itself.
			long[] high = sides.stream().mapToLong(side -> side.max() - side.distance(side.max())).toArray();
			boxes.add(new Nearest.Box(sides.stream().mapToLong(Climate.Parameter::min).toArray(), high, handicap, number));
		}
		climates = new Nearest(boxes);
	}

	/** Nothing if the game has to do it. */
	public static @Nullable BiomePicker of(BiomeSource source) {
		if (!Modules.FAST_WORLD_LOAD.on() || !OnlyTheGame.MAKES_LAND || source.getClass() != MultiNoiseBiomeSource.class) return null;
		return ((Keeper) ((MultiNoiseBiomeSourceAccess) source).pneumono$climates()).pneumono$picker();
	}

	/**
	 * @param columns temperature, humidity, continentalness, erosion, anything, and weirdness of every column
	 * @param depths for every column from the bottom to the top
	 * @return the biomes in the same order, or nothing if two of them fit just as well somewhere. The game then takes the one that it found
	 * last, so it has to go through the whole chunk in its own way.
	 */
	public Holder<Biome> @Nullable [] pick(long[][] columns, long[][] depths) {
		long[] from = columns[0].clone(), to = columns[0].clone();
		for (long[] column : columns) {
			for (int i = 0; i < column.length; i++) {
				from[i] = Math.min(from[i], column[i]);
				to[i] = Math.max(to[i], column[i]);
			}
		}
		Nearest.Some some = climates.near(from, to);
		@SuppressWarnings("unchecked") Holder<Biome>[] picked = new Holder[columns.length * depths[0].length];
		int next = 0;
		for (int n = 0; n < columns.length; n++) {
			some.column(columns[n]);
			for (long depth : depths[n]) {
				int biome = some.at(depth);
				if (biome == Nearest.UNCLEAR) return null;
				picked[next++] = biomes.get(biome);
			}
		}
		return picked;
	}
}
