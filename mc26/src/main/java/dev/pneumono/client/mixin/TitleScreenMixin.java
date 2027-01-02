package dev.pneumono.client.mixin;

import com.mojang.realmsclient.gui.screens.RealmsNotificationsScreen;
import dev.pneumono.client.platform.PlainScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets our title screen draw what every screen draws. Mods like Essential add their own things to that. */
@Mixin(TitleScreen.class)
abstract class TitleScreenMixin extends Screen implements PlainScreen {
	@Shadow private RealmsNotificationsScreen realmsNotificationsScreen;

	private TitleScreenMixin(Component title) {
		super(title);
	}

	@Override
	public void pneumono$drawPlain(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
	}

	@Override
	public void pneumono$drawRealmsNews(GuiGraphicsExtractor graphics) {
		if (realmsNotificationsScreen != null) realmsNotificationsScreen.extractRenderState(graphics);
	}
}
