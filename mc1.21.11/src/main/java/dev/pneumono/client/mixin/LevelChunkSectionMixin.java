package dev.pneumono.client.mixin;

import dev.pneumono.client.early.NewSection;
import dev.pneumono.client.platform.GroundBuilder;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayList;
import java.util.List;

@Mixin(LevelChunkSection.class)
abstract class LevelChunkSectionMixin implements NewSection, GroundBuilder.Cube {
	@Shadow private short nonEmptyBlockCount;
	@Shadow private short tickingFluidCount;
	@Shadow @Final private PalettedContainer<BlockState> states;
	/** With this many, four bits per block are enough. */
	@Unique private static final int PNEUMONO$KINDS = 16;
	@Unique private boolean pneumono$toCount;

	@Shadow
	public abstract void recalcBlockCounts();

	@Override
	public void pneumono$put(int x, int y, int z, BlockState block) {
		states.getAndSetUnchecked(x, y, z, block);
		if (pneumono$toCount) return;
		pneumono$toCount = true;
		nonEmptyBlockCount = SOME;
	}

	/** The way in which a server sends them, because that puts in all blocks at once. */
	@Override
	public void pneumono$fill(byte[] blocks, List<BlockState> kinds) {
		if (kinds.size() > PNEUMONO$KINDS || states.maybeHas(block -> block != kinds.getFirst())) {
			for (int n = 0; n < SIZE; n++) if (blocks[n] != 0) pneumono$put(n & 15, n >> 8, n >> 4 & 15, kinds.get(blocks[n] & 255));
			return;
		}
		int[] numbers = new int[PNEUMONO$KINDS];
		List<BlockState> here = new ArrayList<>(List.of(kinds.getFirst()));
		long[] packed = new long[SIZE / 16];
		for (int n = 0; n < SIZE; n++) {
			int kind = blocks[n];
			if (kind != 0 && numbers[kind] == 0) {
				numbers[kind] = here.size();
				here.add(kinds.get(kind));
			}
			packed[n >> 4] |= (long) numbers[kind] << (n & 15) * 4;
		}
		FriendlyByteBuf sent = new FriendlyByteBuf(Unpooled.buffer(SIZE / 2 + 64));
		sent.writeByte(4);
		sent.writeVarInt(here.size());
		for (BlockState block : here) sent.writeVarInt(Block.getId(block));
		sent.writeFixedSizeLongArray(packed);
		// The game holds on to it while it makes the ground
		states.release();
		states.read(sent);
		states.acquire();
		pneumono$toCount = true;
		nonEmptyBlockCount = SOME;
	}

	/** When the game counts all blocks at once, water counts twice, and only lava as something that moves. One by one, water counts once and moves too. */
	@Override
	public void pneumono$count() {
		if (!pneumono$toCount) return;
		pneumono$toCount = false;
		recalcBlockCounts();
		if (!states.maybeHas(block -> !block.getFluidState().isEmpty())) return;
		int[] wet = {0};
		states.count((block, number) -> {
			if (!block.getFluidState().isEmpty()) wet[0] += number;
		});
		nonEmptyBlockCount -= (short) wet[0];
		tickingFluidCount = (short) wet[0];
	}
}
