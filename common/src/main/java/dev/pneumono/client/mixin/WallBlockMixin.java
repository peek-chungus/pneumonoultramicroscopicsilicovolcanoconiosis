package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.start.EarlyStart;
import dev.pneumono.client.start.WallShapes;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Function;

@Mixin(WallBlock.class)
abstract class WallBlockMixin {
	/** Walls of mods that are more than a wall may look different. */
	@ModifyArg(method = "makeShapes", index = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/WallBlock;getShapeForEachState(Ljava/util/function/Function;[Lnet/minecraft/world/level/block/state/properties/Property;)Ljava/util/function/Function;"))
	private Function<BlockState, VoxelShape> pneumono$share(Function<BlockState, VoxelShape> shape, @Local(argsOnly = true, ordinal = 0) float post, @Local(argsOnly = true, ordinal = 1) float side) {
		return EarlyStart.quick() && getClass() == (Object) WallBlock.class ? WallShapes.share(post, side, shape) : shape;
	}
}
