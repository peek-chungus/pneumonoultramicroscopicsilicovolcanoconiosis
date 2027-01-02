package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.NameChanger;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The name changer leaves alone what the player types, or the cursor would not be where the letters are. */
@Mixin({EditBox.class, MultilineTextField.class})
abstract class TypedNamesMixin {
	@WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"), require = 0)
	private int pneumono$typed(Font font, String text, Operation<Integer> width) {
		NameChanger.startTyped();
		try {
			return width.call(font, text);
		} finally {
			NameChanger.endTyped();
		}
	}
}
