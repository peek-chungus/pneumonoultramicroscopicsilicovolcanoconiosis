package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.gui.GameWidgets;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.ClippedElements;
import dev.pneumono.client.platform.Draw;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Function;

@Mixin(GuiGraphicsExtractor.class)
abstract class GuiGraphicsExtractorMixin implements ClippedElements {
	@Unique private Function<ScreenRectangle, GuiElementRenderState> pneumono$element;

	@Shadow public abstract void fill(int x1, int y1, int x2, int y2, int color);

	/** The part of the screen that may be drawn on is known in here only. So a rectangle is drawn, and the element takes its place. */
	@Override
	public void pneumono$add(Function<ScreenRectangle, GuiElementRenderState> element) {
		pneumono$element = element;
		try {
			fill(0, 0, 1, 1, 0);
		} finally {
			pneumono$element = null;
		}
	}

	@WrapOperation(method = "innerFill", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addGuiElement(Lnet/minecraft/client/renderer/state/gui/GuiElementRenderState;)V"))
	private void pneumono$addInstead(GuiRenderState state, GuiElementRenderState rectangle, Operation<Void> add) {
		add.call(state, pneumono$element == null ? rectangle : pneumono$element.apply(rectangle.scissorArea()));
	}

	/** Widgets ask here where the mouse is. The client's screens draw them at another size than the game's GUI. */
	@ModifyReturnValue(method = {"mouseX", "mouseY"}, at = @At("RETURN"))
	private int pneumono$widgetMouse(int position) {
		return ClientScreen.widgetMouse(position);
	}

	/** Buttons, sliders and text boxes of every menu are pictures that come through here. */
	@Inject(method = "blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIIII)V", at = @At("HEAD"), cancellable = true)
	private void pneumono$widget(GuiPipeline pipeline, Identifier picture, int x, int y, int width, int height, int color, CallbackInfo info) {
		if (!GameWidgets.wants(picture)) return;
		GameWidgets.draw(new Draw((GuiGraphicsExtractor) (Object) this), picture, x, y, width, height, color);
		info.cancel();
	}
}
