package dev.pneumono.client.mixin;

import dev.pneumono.client.NameChanger;
import net.minecraft.client.gui.Font;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The name changer, for how wide a plain text is. */
@Mixin(Font.class)
abstract class PlainNamesMixin {
	@ModifyVariable(method = "width(Ljava/lang/String;)I", at = @At("HEAD"), argsOnly = true)
	private String pneumono$name(String text) {
		return NameChanger.text(text);
	}
}
