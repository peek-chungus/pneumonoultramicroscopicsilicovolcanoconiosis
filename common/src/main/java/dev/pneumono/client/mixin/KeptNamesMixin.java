package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.NameChanger;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.MutableComponent;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** A text remembers what it looks like when it is drawn. It has to look again when the name changer gets another name. */
@Mixin(MutableComponent.class)
abstract class KeptNamesMixin {
	@Unique
	private int pneumono$names;

	@ModifyExpressionValue(method = "getVisualOrderText", at = @At(value = "FIELD", target = "Lnet/minecraft/network/chat/MutableComponent;decomposedWith:Lnet/minecraft/locale/Language;", opcode = Opcodes.GETFIELD))
	private Language pneumono$again(Language language) {
		if (pneumono$names == NameChanger.version) return language;
		pneumono$names = NameChanger.version;
		return null;
	}
}
