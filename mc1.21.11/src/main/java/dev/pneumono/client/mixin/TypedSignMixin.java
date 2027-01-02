package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.NameChanger;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import org.spongepowered.asm.mixin.Mixin;

/** The same as {@link TypedNamesMixin} for the lines of a sign. */
@Mixin(AbstractSignEditScreen.class)
abstract class TypedSignMixin {
	@WrapMethod(method = "renderSignText", require = 0)
	private void pneumono$typed(GuiGraphics graphics, Operation<Void> draw) {
		NameChanger.startTyped();
		try {
			draw.call(graphics);
		} finally {
			NameChanger.endTyped();
		}
	}
}
