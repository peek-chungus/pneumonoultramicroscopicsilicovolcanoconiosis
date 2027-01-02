package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Overlay;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(Minecraft.class)
abstract class PlayWhileLoadingMixin {
	/** Singleplayer stops for screens that pause. */
	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Overlay;isPauseScreen()Z"))
	private boolean pneumono$goOn(Overlay overlay, Operation<Boolean> pauses) {
		return !Modules.KEEP_PLAYING.seeThrough(overlay) && pauses.call(overlay);
	}

	/** Attacking, using, the inventory and all the other keys. */
	@ModifyExpressionValue(method = "tick", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;overlay:Lnet/minecraft/client/gui/screens/Overlay;", opcode = Opcodes.GETFIELD),
			slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;clearCache()V")))
	private Overlay pneumono$keysWhileLoading(Overlay overlay) {
		return Modules.KEEP_PLAYING.blocking(overlay);
	}

	@ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;overlay:Lnet/minecraft/client/gui/screens/Overlay;", opcode = Opcodes.GETFIELD))
	private Overlay pneumono$commandWhileLoading(Overlay overlay) {
		return Modules.KEEP_PLAYING.blocking(overlay);
	}
}
