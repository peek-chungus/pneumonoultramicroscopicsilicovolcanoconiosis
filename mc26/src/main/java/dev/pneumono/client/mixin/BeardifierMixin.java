package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.early.Buildings;
import dev.pneumono.client.platform.GroundAtBuildings;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Adds and takes away ground around the buildings next to a chunk. */
@Mixin(Beardifier.class)
abstract class BeardifierMixin implements Buildings.Keeper {
	@Unique private Buildings pneumono$buildings;

	@Override
	public Buildings pneumono$buildings() {
		Buildings buildings = pneumono$buildings;
		return buildings != null ? buildings : (pneumono$buildings = new Buildings((BeardifierAccess) this));
	}

	@WrapMethod(method = "sampleVolume")
	private void pneumono$partByPart(SamplerContext context, DensityBuffer numbers, DensityVolume blocks, Operation<Void> game) {
		if (Buildings.on() && blocks.stepBlockX() == 1 && blocks.stepBlockY() == 1 && blocks.stepBlockZ() == 1) GroundAtBuildings.add(pneumono$buildings(), numbers, blocks);
		else game.call(context, numbers, blocks);
	}
}
