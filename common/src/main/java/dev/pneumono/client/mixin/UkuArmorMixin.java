package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.Modules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Our Armor tile switches uku's Armor HUD. That mod asks its settings before it draws anything, makes room for its slots or plays its
 * sound, so the answer is no while the tile is off. What the player chose in its settings is not touched.
 */
@Pseudo
@Mixin(targets = "ru.berdinskiybear.armorhud.config.ArmorHudConfig", remap = false)
abstract class UkuArmorMixin {
	@ModifyReturnValue(method = {"isEnabled", "isPlayBreakSound"}, at = @At("RETURN"))
	private boolean pneumono$onlyIfSwitchedOn(boolean chosen) {
		return chosen && !Modules.ARMOR.hides();
	}
}
