package dev.pneumono.client.mixin;

import dev.pneumono.client.gui.KillBanner;
import dev.pneumono.client.gui.ScreenshotPopup;
import dev.pneumono.client.platform.Draw;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.BitSet;

/** The game draws its own popups over every menu, and also calls this while the HUD is hidden. */
@Mixin(ToastManager.class)
abstract class ScreenshotPopupMixin {
	/** So high is one of them. */
	@Unique private static final int SLOT = 32;
	@Shadow @Final private BitSet occupiedSlots;

	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void pneumono$screenshot(GuiGraphicsExtractor graphics, CallbackInfo info) {
		if (!KillBanner.gone()) {
			graphics.nextStratum();
			KillBanner.draw(new Draw(graphics));
		}
		if (ScreenshotPopup.gone()) return;
		graphics.nextStratum();
		ScreenshotPopup.draw(new Draw(graphics), occupiedSlots.length() * SLOT);
	}
}
