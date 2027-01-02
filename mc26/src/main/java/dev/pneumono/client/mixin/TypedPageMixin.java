package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.NameChanger;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import org.spongepowered.asm.mixin.Mixin;

/** The same as {@link TypedNamesMixin} for boxes with many lines, such as a book. */
@Mixin(MultiLineEditBox.class)
abstract class TypedPageMixin {
	@WrapMethod(method = "extractContents", require = 0)
	private void pneumono$typed(GuiGraphicsExtractor graphics, Operation<Void> draw) {
		NameChanger.startTyped();
		try {
			draw.call(graphics);
		} finally {
			NameChanger.endTyped();
		}
	}
}
