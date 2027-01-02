package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.PneumonoClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shulker Box Tooltip can ask servers that have it too for what is in the ender chest, and tells every server about itself for that. This
 * is its own setting "server integration", which stays off here: the mod then sends nothing and shows no ender chests.
 */
@Pseudo
@Mixin(targets = "com.misterpemodder.shulkerboxtooltip.impl.network.fabric.ClientNetworkingImpl", remap = false)
abstract class ShulkerServersMixin {
	@ModifyExpressionValue(method = "init", at = @At(value = "FIELD",
			target = "Lcom/misterpemodder/shulkerboxtooltip/impl/config/Configuration$PreviewCategory;serverIntegration:Z"))
	private static boolean pneumono$withoutServers(boolean chosen) {
		return chosen && PneumonoClient.BASELINE;
	}
}
