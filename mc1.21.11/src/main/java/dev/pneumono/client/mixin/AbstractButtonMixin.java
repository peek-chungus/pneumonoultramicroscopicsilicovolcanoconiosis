package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.gui.ButtonLook;
import dev.pneumono.client.platform.Draw;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Lets the client's screens give a button another look. Every other button is drawn as always. */
@Mixin(AbstractButton.class)
abstract class AbstractButtonMixin extends AbstractWidget implements ButtonLook.Holder {
	@Unique private ButtonLook pneumono$look;

	private AbstractButtonMixin(int x, int y, int width, int height, Component message) {
		super(x, y, width, height, message);
	}

	@Override
	public ButtonLook pneumono$look() {
		return pneumono$look;
	}

	@Override
	public void pneumono$look(ButtonLook look) {
		pneumono$look = look;
	}

	@WrapOperation(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/AbstractButton;renderContents(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
	private void pneumono$draw(AbstractButton button, GuiGraphics graphics, int mouseX, int mouseY, float partialTicks, Operation<Void> draw) {
		if (pneumono$look == null) draw.call(button, graphics, mouseX, mouseY, partialTicks);
		else pneumono$look.draw(new Draw(graphics), this);
	}
}
