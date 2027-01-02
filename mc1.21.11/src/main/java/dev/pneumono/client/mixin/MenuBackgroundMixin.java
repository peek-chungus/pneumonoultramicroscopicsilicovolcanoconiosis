package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.GlassPane;
import dev.pneumono.client.gui.Scenery;
import dev.pneumono.client.platform.Draw;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Puts the client's volcano behind the game's menus in the place of its panorama. */
@Mixin(Screen.class)
abstract class MenuBackgroundMixin {
	/** The volcano is blurred already, and once more would only cost time. */
	@Unique private boolean pneumono$blurred;

	@WrapMethod(method = "renderPanorama")
	private void pneumono$volcano(GuiGraphics graphics, float partialTicks, Operation<Void> panorama) {
		pneumono$blurred = Modules.LOOK.on();
		if (pneumono$blurred) Scenery.SHARED.drawDark(new Draw(graphics));
		else panorama.call(graphics, partialTicks);
	}

	@WrapMethod(method = "renderBlurredBackground")
	private void pneumono$blurOnce(GuiGraphics graphics, Operation<Void> blur) {
		GlassPane.leave();
		if (!pneumono$blurred) blur.call(graphics);
		pneumono$blurred = false;
	}
}
