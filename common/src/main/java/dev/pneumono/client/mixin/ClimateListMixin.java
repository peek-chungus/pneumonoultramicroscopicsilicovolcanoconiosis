package dev.pneumono.client.mixin;

import com.mojang.datafixers.util.Pair;
import dev.pneumono.client.early.BiomePicker;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;

/** The biomes of a dimension, and the climate that each one likes. */
@Mixin(Climate.ParameterList.class)
abstract class ClimateListMixin<T> implements BiomePicker.Keeper {
	@Shadow @Final private List<Pair<Climate.ParameterPoint, T>> values;
	@Unique private volatile BiomePicker pneumono$picker;

	@Override
	public BiomePicker pneumono$picker() {
		BiomePicker picker = pneumono$picker;
		if (picker == null) pneumono$picker = picker = new BiomePicker(values);
		return picker;
	}
}
