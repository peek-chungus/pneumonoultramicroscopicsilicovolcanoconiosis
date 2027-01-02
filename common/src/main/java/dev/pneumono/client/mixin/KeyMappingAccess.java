package dev.pneumono.client.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How often a key was pressed since the game last looked. */
@Mixin(KeyMapping.class)
public interface KeyMappingAccess {
	@Accessor("clickCount")
	int pneumono$clickCount();

	@Accessor("clickCount")
	void pneumono$setClickCount(int count);
}
