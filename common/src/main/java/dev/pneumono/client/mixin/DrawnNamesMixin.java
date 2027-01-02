package dev.pneumono.client.mixin;

import dev.pneumono.client.NameChanger;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The name changer: every text goes through here before it is drawn. */
@Mixin(ClientLanguage.class)
abstract class DrawnNamesMixin {
	@ModifyVariable(method = "getVisualOrder(Lnet/minecraft/network/chat/FormattedText;)Lnet/minecraft/util/FormattedCharSequence;", at = @At("HEAD"), argsOnly = true)
	private FormattedText pneumono$name(FormattedText text) {
		return NameChanger.text(text);
	}
}
