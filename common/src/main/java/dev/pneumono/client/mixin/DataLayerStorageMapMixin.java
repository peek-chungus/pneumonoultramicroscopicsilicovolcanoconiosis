package dev.pneumono.client.mixin;

import dev.pneumono.client.LightTable;
import dev.pneumono.client.Modules;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the light in a table that is cheap to copy, see {@link LightTable}. */
@Mixin(DataLayerStorageMap.class)
abstract class DataLayerStorageMapMixin {
	@Shadow @Final @Mutable protected Long2ObjectOpenHashMap<DataLayer> map;

	/** Copies get here with a table that is already one of ours. */
	@Inject(method = "<init>", at = @At("RETURN"))
	private void pneumono$cheapToCopy(CallbackInfo info) {
		if (map.getClass() == Long2ObjectOpenHashMap.class && map.isEmpty() && Modules.FAST_WORLD_LOAD.on()) map = new LightTable();
	}
}
