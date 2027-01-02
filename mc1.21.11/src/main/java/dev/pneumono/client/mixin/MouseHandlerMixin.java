package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Clicks;
import dev.pneumono.client.Modules;
import dev.pneumono.client.ZoomState;
import dev.pneumono.client.camera.OwnCamera;
import dev.pneumono.client.platform.NewestMouse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.List;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;

	@Inject(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
	private void pneumono$countClick(long handle, MouseButtonInfo button, int action, CallbackInfo info, @Local InputConstants.Key key) {
		Clicks.pressed(key);
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void pneumono$scroll(long handle, double x, double y, CallbackInfo info) {
		if (handle == minecraft.getWindow().handle() && (ZoomState.scroll(x, y) || OwnCamera.scroll(x, y))) info.cancel();
	}

	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void pneumono$turn(LocalPlayer player, double x, double y, Operation<Void> turn) {
		double scale = ZoomState.turnScale();
		if (!OwnCamera.turn(x * scale, y * scale)) turn.call(player, x * scale, y * scale);
	}

	@WrapMethod(method = "onButton")
	private void pneumono$clickInTurn(long window, MouseButtonInfo button, int action, Operation<Void> click) {
		NewestMouse.handle(() -> click.call(window, button, action));
	}

	@WrapMethod(method = "onScroll")
	private void pneumono$scrollInTurn(long window, double x, double y, Operation<Void> scroll) {
		NewestMouse.handle(() -> scroll.call(window, x, y));
	}

	@WrapMethod(method = "onDrop")
	private void pneumono$filesInTurn(long window, List<Path> files, int failed, Operation<Void> drop) {
		NewestMouse.handle(() -> drop.call(window, files, failed));
	}

	@ModifyExpressionValue(method = {"onButton", "onScroll", "handleAccumulatedMovement"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;"))
	private Overlay pneumono$useWhileLoading(Overlay overlay) {
		return Modules.KEEP_PLAYING.blocking(overlay);
	}
}
