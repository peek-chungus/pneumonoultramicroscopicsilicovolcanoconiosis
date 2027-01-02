package dev.pneumono.client.mixin;

import dev.pneumono.client.platform.Ores;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OreFeature.class)
abstract class OreFeatureMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void pneumono$placeRows(FeaturePlaceContext<OreConfiguration> clump, CallbackInfoReturnable<Boolean> info) {
		if (Ores.canPlace((OreFeature) (Object) this, clump.level(), clump.config())) info.setReturnValue(Ores.place(clump.level(), clump.random(), clump.origin(), clump.config()));
	}
}
