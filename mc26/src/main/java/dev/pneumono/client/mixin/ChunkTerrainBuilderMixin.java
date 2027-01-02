package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.Modules;
import dev.pneumono.client.early.NewSection;
import dev.pneumono.client.platform.GroundCover;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/** Puts the blocks of one chunk in place. */
@Mixin(ChunkTerrainBuilder.class)
abstract class ChunkTerrainBuilderMixin {
	@WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/material/rule/MaterialRule;compile(Lnet/minecraft/world/level/levelgen/material/MaterialRuleContext;)Lnet/minecraft/world/level/levelgen/material/rule/RuleEvaluator;"))
	private RuleEvaluator pneumono$askOnlyWhatMatters(MaterialRule rules, MaterialRuleContext context, Operation<RuleEvaluator> all, @Local(argsOnly = true) RandomState random, @Local(argsOnly = true) Set<Holder<Biome>> biomes) {
		RuleEvaluator some = GroundCover.of(rules, context, random, biomes);
		return some != null ? some : all.call(rules, context);
	}

	@WrapOperation(method = "setBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"))
	private static BlockState pneumono$countLater(LevelChunkSection section, int x, int y, int z, BlockState block, boolean check, Operation<BlockState> game) {
		if (!Modules.FAST_WORLD_LOAD.on()) return game.call(section, x, y, z, block, check);
		((NewSection) section).pneumono$put(x, y, z, block);
		return null;
	}

	@Inject(method = "fillChunk", at = @At("RETURN"))
	private void pneumono$count(CallbackInfo info, @Local(argsOnly = true) ChunkAccess chunk) {
		NewSection.countAll(chunk);
	}
}
