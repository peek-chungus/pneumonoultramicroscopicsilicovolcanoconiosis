package dev.pneumono.client.mixin;

import dev.pneumono.client.world.StructureBiomes;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(Structure.class)
abstract class StructureBiomesMixin {
	@Shadow public abstract StructureType<?> type();

	@Inject(method = "findValidGenerationPoint", at = @At("HEAD"), cancellable = true)
	private void pneumono$askForBiomeFirst(Structure.GenerationContext context, CallbackInfoReturnable<Optional<Structure.GenerationStub>> info) {
		if (StructureBiomes.allWrong(type(), context)) info.setReturnValue(Optional.empty());
	}
}
