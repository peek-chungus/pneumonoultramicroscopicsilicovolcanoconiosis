package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Overlay;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Gui.class)
abstract class PlayWhileLoadingMixin {
	/** Singleplayer stops for screens that pause. */
	@WrapOperation(method = "isPausing", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Overlay;isPausing()Z"))
	private boolean pneumono$goOn(Overlay overlay, Operation<Boolean> pauses) {
		return !Modules.KEEP_PLAYING.seeThrough(overlay) && pauses.call(overlay);
	}

	@ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/Gui;overlay:Lnet/minecraft/client/gui/screens/Overlay;", opcode = Opcodes.GETFIELD))
	private Overlay pneumono$commandWhileLoading(Overlay overlay) {
		return Modules.KEEP_PLAYING.blocking(overlay);
	}
}
