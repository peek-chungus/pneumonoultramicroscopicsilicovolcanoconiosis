package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.NameChanger;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.entity.SignText;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** The same as {@link KeptNamesMixin} for signs, which keep their lines. */
@Mixin(SignText.class)
abstract class SignNamesMixin {
	@Unique
	private int pneumono$names;

	@ModifyExpressionValue(method = "getRenderMessages", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/block/entity/SignText;renderMessages:[Lnet/minecraft/util/FormattedCharSequence;", opcode = Opcodes.GETFIELD, ordinal = 0))
	private FormattedCharSequence[] pneumono$again(FormattedCharSequence[] lines) {
		if (pneumono$names == NameChanger.version) return lines;
		pneumono$names = NameChanger.version;
		return null;
	}
}
