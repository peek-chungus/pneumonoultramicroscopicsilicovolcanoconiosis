package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.gui.Font;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.vulkanmod.config.gui.render.GuiRenderer;
import net.vulkanmod.config.gui.widget.VAbstractWidget;
import net.vulkanmod.config.gui.widget.VTextInputWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The search in VulkanMod's video settings. */
@Mixin(VTextInputWidget.class)
abstract class VTextInputWidgetMixin extends VAbstractWidget {
	/** It left out spaces, so it found nothing for two words. */
	@ModifyExpressionValue(method = "keyPressed", require = 0, at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwGetKeyName(II)Ljava/lang/String;", remap = false))
	private String pneumono$space(String name, KeyEvent key) {
		return name == null && key.key() == InputConstants.KEY_SPACE && !PneumonoClient.BASELINE ? " " : name;
	}

	/** A long text ran over the button next to it, and in a small window its hint did too. */
	@WrapOperation(method = "renderWidget", require = 0, at = @At(value = "INVOKE", target = "Lnet/vulkanmod/config/gui/render/GuiRenderer;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
	private void pneumono$cutOff(Font font, Component text, int left, int top, int color, Operation<Void> draw) {
		if (!PneumonoClient.BASELINE) GuiRenderer.enableScissor(x, y, x + width - 4, y + height);
		draw.call(font, text, left, top, color);
		if (!PneumonoClient.BASELINE) GuiRenderer.disableScissor();
	}
}
