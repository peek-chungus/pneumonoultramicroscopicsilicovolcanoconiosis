package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The name of the client in front of what the game calls its window, such as "Minecraft* 1.21.11 - Singleplayer". */
@Mixin(Minecraft.class)
abstract class WindowTitleMixin {
	@ModifyReturnValue(method = "createTitle", at = @At("RETURN"))
	private String pneumono$name(String title) {
		return Modules.LOOK.on() ? PneumonoClient.NAME + " - " + title : title;
	}
}
