package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.world.StructureBiomes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(JigsawPlacement.class)
abstract class VillageBiomesMixin {
	/** Villages and others that are put together from pieces. Where their middle is depends on the first piece. */
	@Inject(method = "addPieces(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;Lnet/minecraft/core/Holder;Ljava/util/Optional;ILnet/minecraft/core/BlockPos;ZLjava/util/Optional;Lnet/minecraft/world/level/levelgen/structure/structures/JigsawStructure$MaxDistance;Lnet/minecraft/world/level/levelgen/structure/pools/alias/PoolAliasLookup;Lnet/minecraft/world/level/levelgen/structure/pools/DimensionPadding;Lnet/minecraft/world/level/levelgen/structure/templatesystem/LiquidSettings;)Ljava/util/Optional;",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;getFirstFreeHeight(IILnet/minecraft/world/level/levelgen/Heightmap$Types;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/world/level/levelgen/RandomState;)I"), cancellable = true)
	private static void pneumono$askForBiomeFirst(CallbackInfoReturnable<Optional<Structure.GenerationStub>> info, @Local(argsOnly = true) Structure.GenerationContext context, @Local(argsOnly = true) BlockPos start, @Local Vec3i toStart, @Local(ordinal = 1) int x, @Local(ordinal = 2) int z) {
		if (StructureBiomes.allWrong(context, x, z, start.getY() + toStart.getY())) info.setReturnValue(Optional.empty());
	}
}
