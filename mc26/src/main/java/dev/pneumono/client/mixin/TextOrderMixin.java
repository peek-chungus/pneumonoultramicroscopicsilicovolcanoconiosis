package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.Modules;
import dev.pneumono.client.NameChanger;
import dev.pneumono.client.TextOrder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Works out the order of the letters once for each plain text, not in every frame. */
@Mixin(GuiGraphicsExtractor.class)
abstract class TextOrderMixin {
	@WrapOperation(method = "text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/locale/Language;getVisualOrder(Lnet/minecraft/network/chat/FormattedText;)Lnet/minecraft/util/FormattedCharSequence;"), require = 0)
	private FormattedCharSequence pneumono$once(Language language, FormattedText formatted, Operation<FormattedCharSequence> workOut, @Local(argsOnly = true) String text) {
		if (!Modules.FAST_DRAWING.on() || NameChanger.typing()) return workOut.call(language, formatted);
		FormattedCharSequence order = TextOrder.get(language, text);
		if (order == null) TextOrder.put(text, order = workOut.call(language, formatted));
		return order;
	}
}
