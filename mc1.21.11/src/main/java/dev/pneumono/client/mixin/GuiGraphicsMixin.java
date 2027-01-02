package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.pneumono.client.gui.GameWidgets;
import dev.pneumono.client.platform.ClippedElements;
import dev.pneumono.client.platform.Draw;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Function;

/** The part of the screen that may be drawn on is known in here only. So a rectangle is drawn, and another element takes its place. */
@Mixin(GuiGraphics.class)
abstract class GuiGraphicsMixin implements ClippedElements {
	@Unique private Function<ScreenRectangle, GuiElementRenderState> pneumono$element;

	@Shadow public abstract void fill(int x1, int y1, int x2, int y2, int color);

	@Override
	public void pneumono$add(Function<ScreenRectangle, GuiElementRenderState> element) {
		pneumono$element = element;
		try {
			fill(0, 0, 1, 1, 0);
		} finally {
			pneumono$element = null;
		}
	}

	@WrapOperation(method = "submitColoredRectangle", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/state/GuiRenderState;submitGuiElement(Lnet/minecraft/client/gui/render/state/GuiElementRenderState;)V"))
	private void pneumono$addInstead(GuiRenderState state, GuiElementRenderState rectangle, Operation<Void> add) {
		add.call(state, pneumono$element == null ? rectangle : pneumono$element.apply(rectangle.scissorArea()));
	}

	/** Buttons, sliders and text boxes of every menu are pictures that come through here. */
	@Inject(method = "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V", at = @At("HEAD"), cancellable = true)
	private void pneumono$widget(RenderPipeline pipeline, Identifier picture, int x, int y, int width, int height, int color, CallbackInfo info) {
		if (!GameWidgets.wants(picture)) return;
		GameWidgets.draw(new Draw((GuiGraphics) (Object) this), picture, x, y, width, height, color);
		info.cancel();
	}
}
