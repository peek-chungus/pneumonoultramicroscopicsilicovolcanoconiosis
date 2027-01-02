package dev.pneumono.client.mixin;

import dev.pneumono.client.NameChanger;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The name changer: texts are measured and cut into lines with the name that they get when they are drawn. */
@Mixin(StringSplitter.class)
abstract class TextNamesMixin {
	@ModifyVariable(method = {"stringWidth(Lnet/minecraft/network/chat/FormattedText;)F",
			"headByWidth(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/network/chat/Style;)Lnet/minecraft/network/chat/FormattedText;",
			"splitLines(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/network/chat/Style;Ljava/util/function/BiConsumer;)V"}, at = @At("HEAD"), argsOnly = true)
	private FormattedText pneumono$name(FormattedText text) {
		return NameChanger.text(text);
	}
}
