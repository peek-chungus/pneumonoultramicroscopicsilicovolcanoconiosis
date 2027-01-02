package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A new install goes straight to the title screen. The game would first ask about the narrator, which Ctrl and B still turn on. */
@Mixin(Minecraft.class)
abstract class FirstStartMixin {
	@ModifyExpressionValue(method = "addInitialScreens", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;onboardAccessibility:Z"))
	private boolean pneumono$noNarratorScreen(boolean asks) {
		return asks && PneumonoClient.BASELINE;
	}
}
