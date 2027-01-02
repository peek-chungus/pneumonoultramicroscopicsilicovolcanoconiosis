package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.pneumono.client.start.KeptClasses;
import net.minecraft.CrashReport;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class CrashMixin {
	/** The game can also crash while it closes. */
	@Inject(method = "crash", at = @At("HEAD"))
	private static void pneumono$crashed(CallbackInfo info, @Local(argsOnly = true) CrashReport report) {
		KeptClasses.crashed(report.getException());
	}
}
