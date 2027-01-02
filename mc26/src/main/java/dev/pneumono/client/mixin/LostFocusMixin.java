package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The pause menu would stop the auto clicker as soon as the player looks at another window. */
@Mixin(Minecraft.class)
abstract class LostFocusMixin {
	@ModifyExpressionValue(method = "pauseIfInactive", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;pauseOnLostFocus:Z"))
	private boolean pneumono$keepClicking(boolean pause) {
		return pause && !Modules.AUTO_CLICKER.ignoresLostFocus();
	}
}
