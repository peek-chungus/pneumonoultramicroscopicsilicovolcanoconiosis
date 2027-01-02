package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.input.MouseButtonEvent;
import net.vulkanmod.config.gui.GuiElement;
import net.vulkanmod.config.gui.VOptionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** The scroll bar in VulkanMod's video settings is outside of the list it belongs to, so the mouse could not grab it. */
@Mixin(VOptionList.class)
abstract class VOptionListMixin extends GuiElement {
	@Shadow boolean scrolling;

	@Shadow
	public abstract int getMaxScroll();

	@ModifyReturnValue(method = "mouseClicked", at = @At("RETURN"), require = 0)
	private boolean pneumono$grabBar(boolean taken, MouseButtonEvent click, boolean twice) {
		return taken || scrolling && getMaxScroll() > 0 && click.y() >= y && click.y() <= y + height && !PneumonoClient.BASELINE;
	}
}
