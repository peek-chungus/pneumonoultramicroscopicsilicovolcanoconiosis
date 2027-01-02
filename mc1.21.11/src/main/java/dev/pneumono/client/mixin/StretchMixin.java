package dev.pneumono.client.mixin;

import dev.pneumono.client.platform.GroundColumns;
import it.unimi.dsi.fastutil.doubles.Double2DoubleFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Turns a number into how much long caves are stretched. */
@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$WeirdScaledSampler$RarityValueMapper")
abstract class StretchMixin implements GroundColumns.Stretch {
	@Shadow @Final Double2DoubleFunction mapper;

	@Override
	public double pneumono$stretch(double number) {
		return mapper.get(number);
	}
}
