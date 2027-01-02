package dev.pneumono.client.mixin;

import net.minecraft.world.level.levelgen.Aquifer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Fills the caves of a chunk with water and lava: see {@link dev.pneumono.client.early.Lakes}. */
@Mixin(Aquifer.NoiseBasedAquifer.class)
public interface NoiseBasedAquiferAccess {
	/** Above this height there is nothing but air, or the sea. */
	@Accessor("skipSamplingAboveY") int pneumono$waterUpTo();

	@Accessor("globalFluidPicker") Aquifer.FluidPicker pneumono$sea();

	@Accessor("aquiferLocationCache") long[] pneumono$points();

	@Accessor("minGridX") int pneumono$firstX();

	@Accessor("minGridY") int pneumono$firstY();

	@Accessor("minGridZ") int pneumono$firstZ();

	@Accessor("gridSizeX") int pneumono$countX();

	@Accessor("gridSizeZ") int pneumono$countZ();

	/** The water level of a point. */
	@Invoker("getAquiferStatus") Aquifer.FluidStatus pneumono$level(int point);
}
