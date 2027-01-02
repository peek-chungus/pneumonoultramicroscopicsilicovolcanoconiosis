package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.vulkanmod.config.gui.render.GuiRenderer;
import net.vulkanmod.config.gui.widget.OptionWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** In a small window, long names in VulkanMod's video settings ran into the buttons next to them. Now they move, as long values already did. */
@Mixin(value = OptionWidget.class, remap = false)
abstract class OptionWidgetMixin {
	@Shadow public int controlX;

	@WrapOperation(method = "renderWidget", require = 0, at = @At(value = "INVOKE", target = "Lnet/vulkanmod/config/gui/render/GuiRenderer;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)V", remap = true))
	private void pneumono$keepOffButtons(Font font, FormattedCharSequence name, int x, int y, int color, Operation<Void> draw) {
		int room = controlX - x - 4, tooMuch = font.width(name) - room;
		if (tooMuch <= 0 || PneumonoClient.BASELINE) {
			draw.call(font, name, x, y, color);
			return;
		}
		double turn = Math.cos(Math.PI * 2 * Util.getMillis() / 1000 / Math.max(tooMuch * 0.5, 3));
		int moved = (int) ((Math.sin(Math.PI / 2 * turn) / 2 + 0.5) * tooMuch);
		GuiRenderer.enableScissor(x, y - 2, x + room, y + font.lineHeight + 2);
		draw.call(font, name, x - moved, y, color);
		GuiRenderer.disableScissor();
	}
}
