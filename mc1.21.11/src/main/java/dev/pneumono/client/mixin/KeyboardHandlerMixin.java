package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Clicks;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.MenuTap;
import dev.pneumono.client.platform.NewestMouse;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
	/** Attack and use can be on a keyboard key too. */
	@Inject(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
	private void pneumono$countClick(long handle, int action, KeyEvent event, CallbackInfo info, @Local InputConstants.Key key) {
		if (action == InputConstants.PRESS) Clicks.pressed(key);
	}

	@Inject(method = "keyPress", at = @At("HEAD"))
	private void pneumono$beforeKey(long window, int action, KeyEvent event, CallbackInfo info) {
		MenuTap.before();
	}

	@Inject(method = "keyPress", at = @At("RETURN"))
	private void pneumono$menuKey(long window, int action, KeyEvent event, CallbackInfo info) {
		MenuTap.key(action, event);
	}

	@Inject(method = "charTyped", at = @At("HEAD"))
	private void pneumono$letter(long window, CharacterEvent event, CallbackInfo info) {
		MenuTap.typed();
	}

	@WrapMethod(method = "keyPress")
	private void pneumono$keyInTurn(long window, int action, KeyEvent event, Operation<Void> press) {
		NewestMouse.handle(() -> press.call(window, action, event));
	}

	@WrapMethod(method = "charTyped")
	private void pneumono$letterInTurn(long window, CharacterEvent event, Operation<Void> type) {
		NewestMouse.handle(() -> type.call(window, event));
	}

	@ModifyExpressionValue(method = "charTyped", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;"))
	private Overlay pneumono$typeWhileLoading(Overlay overlay) {
		return Modules.KEEP_PLAYING.blocking(overlay);
	}
}
