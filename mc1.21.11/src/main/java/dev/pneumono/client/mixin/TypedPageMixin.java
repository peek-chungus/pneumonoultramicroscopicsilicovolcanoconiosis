package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.NameChanger;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import org.spongepowered.asm.mixin.Mixin;

/** The same as {@link TypedNamesMixin} for boxes with many lines, such as a book. */
@Mixin(MultiLineEditBox.class)
abstract class TypedPageMixin {
	@WrapMethod(method = "renderContents", require = 0)
	private void pneumono$typed(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks, Operation<Void> draw) {
		NameChanger.startTyped();
		try {
			draw.call(graphics, mouseX, mouseY, partialTicks);
		} finally {
			NameChanger.endTyped();
		}
	}
}
