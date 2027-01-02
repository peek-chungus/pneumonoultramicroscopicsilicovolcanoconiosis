package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.Window;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.FullscreenSize;
import net.vulkanmod.config.Config;
import net.vulkanmod.config.video.VideoModeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = VideoModeManager.class, remap = false)
abstract class VideoModeManagerMixin {
	/** See {@link FullscreenSize}. */
	@WrapMethod(method = "checkConfigVideoMode", require = 0)
	private static void pneumono$onlyWhenChosen(Config config, Operation<Void> choose) {
		if (PneumonoClient.BASELINE) choose.call(config);
	}

	@Inject(method = "selectBestMonitor", require = 0, at = @At("HEAD"))
	private static void pneumono$asTheyAreNow(Window window, CallbackInfo info) {
		if (!PneumonoClient.BASELINE) FullscreenSize.readMonitors(window);
	}
}
