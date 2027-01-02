package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.KeepPlaying;
import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.IntSupplier;

@Mixin(LoadingOverlay.class)
abstract class LoadingOverlayMixin {
	@Shadow @Final private static IntSupplier BRAND_BACKGROUND;
	@Shadow @Final private Minecraft minecraft;
	@Shadow private long fadeOutStart;
	@Shadow private long fadeInStart;

	@Shadow
	private void extractProgressBar(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float fade) {}

	/** The fade has two steps of this many milliseconds. Loading is already done by then, but clicks are blocked until it ends. */
	@ModifyExpressionValue(method = "fadeOutAnim", at = @At(value = "CONSTANT", args = "floatValue=1000"))
	private float pneumono$shortFade(float normal) {
		return Modules.QUICK_START.on() ? Math.min(normal, 100) : normal;
	}

	/** The game leaves out the open screen while it loads. Here it can be used, so it goes on top of the loading screen. */
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void pneumono$seeThrough(GuiGraphicsExtractor graphics, CallbackInfo info) {
		if (!Modules.KEEP_PLAYING.seeThrough((Overlay) (Object) this)) return;
		info.cancel();
		float there = KeepPlaying.fade(Util.getMillis(), fadeInStart, fadeOutStart);
		if (there == 0 && fadeOutStart != -1) minecraft.gui.setOverlay(null);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int logoHeight = (int) (Math.min(width * 0.75, height) * 0.25), half = logoHeight * 2, top = height / 2 - logoHeight / 2, bar = (int) (height * 0.8325);
		float cover = Modules.KEEP_PLAYING.cover.get().floatValue() / 100;
		int white = ARGB.white(there * KeepPlaying.logo(cover));
		graphics.nextStratum();
		graphics.fill(0, 0, width, height, ARGB.color(Math.round(there * cover * 255), BRAND_BACKGROUND.getAsInt()));
		graphics.blit(GuiPipeline.MOJANG_LOGO, LoadingOverlay.MOJANG_STUDIOS_LOGO_LOCATION, width / 2 - half, top, -0.0625F, 0, half, logoHeight, 120, 60, 120, 120, white);
		graphics.blit(GuiPipeline.MOJANG_LOGO, LoadingOverlay.MOJANG_STUDIOS_LOGO_LOCATION, width / 2, top, 0.0625F, 60, half, logoHeight, 120, 60, 120, 120, white);
		extractProgressBar(graphics, width / 2 - half, bar - 5, width / 2 + half, bar + 5, there);
		Screen screen = minecraft.gui.screen();
		if (screen == null) return;
		graphics.nextStratum();
		screen.extractRenderStateWithTooltipAndSubtitles(graphics);
	}
}
