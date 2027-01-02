package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.mods.PackMods;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** uku's Totem Counter asks its settings before it shows anything. The answer is no while our tile is off. */
@Pseudo
@Mixin(targets = "net.uku3lig.totemcounter.config.TotemCounterConfig", remap = false)
abstract class TotemCounterMixin {
	@ModifyReturnValue(method = {"isDisplayEnabled", "isCounterEnabled", "isShowInTab", "isColoredXpBar"}, at = @At("RETURN"))
	private boolean pneumono$onlyIfSwitchedOn(boolean chosen) {
		return chosen && !PackMods.TOTEMS.hides();
	}
}
