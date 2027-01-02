package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.early.Buildings;
import dev.pneumono.client.platform.Ground;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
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

	@WrapMethod(method = "fillArray")
	private void pneumono$partByPart(double[] numbers, DensityFunction.ContextProvider blocks, Operation<Void> game) {
		if (Buildings.on() && blocks instanceof Ground.Box box) box.pneumono$add(pneumono$buildings(), numbers);
		else game.call(numbers, blocks);
	}
}
