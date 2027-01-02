package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.PneumonoClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** The library of Walksy's mods draws its whole settings panel once while the game starts, so that it opens faster. Hardly anyone opens it here. */
@Pseudo
@Mixin(targets = "main.walksy.lib.core.render.perf.PanelWarmup", remap = false)
abstract class WalksyWarmupMixin {
	@ModifyReturnValue(method = "ready", at = @At("RETURN"))
	private boolean pneumono$notInEveryStart(boolean ready) {
		return ready && PneumonoClient.BASELINE;
	}
}
