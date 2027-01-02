package dev.pneumono.client.mixin;

import dev.pneumono.client.early.NewSection;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LevelChunkSection.class)
abstract class LevelChunkSectionMixin implements NewSection {
	@Shadow private short nonEmptyBlockCount;
	@Shadow @Final private PalettedContainer<BlockState> states;
	@Unique private boolean pneumono$toCount;

	@Shadow
	public abstract void recalcBlockCounts();

	@Override
	public void pneumono$put(int x, int y, int z, BlockState block) {
		states.setUnchecked(x, y, z, block);
		if (pneumono$toCount) return;
		pneumono$toCount = true;
		nonEmptyBlockCount = SOME;
	}

	@Override
	public void pneumono$count() {
		if (!pneumono$toCount) return;
		pneumono$toCount = false;
		recalcBlockCounts();
	}
}
