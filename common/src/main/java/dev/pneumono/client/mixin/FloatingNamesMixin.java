package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.NameChanger;
import net.minecraft.world.entity.Display;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** The same as {@link KeptNamesMixin} for floating texts, which servers use for their lists of the best players. */
@Mixin(Display.TextDisplay.class)
abstract class FloatingNamesMixin {
	@Unique
	private int pneumono$names;

	@ModifyExpressionValue(method = "cacheDisplay", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/Display$TextDisplay;clientDisplayCache:Lnet/minecraft/world/entity/Display$TextDisplay$CachedInfo;", opcode = Opcodes.GETFIELD, ordinal = 0))
	private Display.TextDisplay.CachedInfo pneumono$again(Display.TextDisplay.CachedInfo lines) {
		if (pneumono$names == NameChanger.version) return lines;
		pneumono$names = NameChanger.version;
		return null;
	}
}
