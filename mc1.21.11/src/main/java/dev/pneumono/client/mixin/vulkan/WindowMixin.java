package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Window;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.FullscreenSize;
import net.vulkanmod.config.video.VideoModeManager;
import net.vulkanmod.config.video.VideoModeSet;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Window.class, priority = 1100)
abstract class WindowMixin {
	/** With two monitors, VulkanMod's "Windowed Fullscreen" always went to the first one, also when the game was on the other. */
	@WrapOperation(method = "setMode", require = 0, at = @At(value = "INVOKE", ordinal = 1, target = "Lorg/lwjgl/glfw/GLFW;glfwSetWindowMonitor(JJIIIII)V", remap = false))
	private void pneumono$stayOnMonitor(long window, long none, int x, int y, int width, int height, int rate, Operation<Void> move) {
		int[] left = {x}, top = {y};
		if (!PneumonoClient.BASELINE) GLFW.glfwGetMonitorPos(VideoModeManager.selectedMonitor, left, top);
		move.call(window, none, left[0], top[0], width, height, rate);
	}

	@ModifyExpressionValue(method = "setMode", require = 0, at = @At(value = "FIELD", target = "Lnet/vulkanmod/config/Config;videoMode:Lnet/vulkanmod/config/video/VideoModeSet$VideoMode;", remap = false))
	private VideoModeSet.VideoMode pneumono$sameAsMonitor(VideoModeSet.VideoMode chosen) {
		return FullscreenSize.of(chosen);
	}
}
