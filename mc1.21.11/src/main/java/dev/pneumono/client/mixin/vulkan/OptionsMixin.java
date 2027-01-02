package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.FullscreenSize;
import dev.pneumono.client.vulkan.VideoRow;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.gui.OptionBlock;
import net.vulkanmod.config.option.Option;
import net.vulkanmod.config.option.Options;
import net.vulkanmod.config.video.VideoModeSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Options.class, remap = false)
abstract class OptionsMixin {
	@ModifyExpressionValue(method = "getVideoOpts", require = 0, at = @At(value = "FIELD", target = "Lnet/vulkanmod/config/Config;videoMode:Lnet/vulkanmod/config/video/VideoModeSet$VideoMode;"))
	private static VideoModeSet.VideoMode pneumono$sameAsMonitor(VideoModeSet.VideoMode chosen) {
		return FullscreenSize.of(chosen);
	}

	/**
	 * VulkanMod keeps the setting for smooth lighting twice, in its own file and in the game's, and shows its own. The game's is the
	 * one that counts. So when a preset, auto-tune or an old settings file had switched it off, VulkanMod's video settings still said ON.
	 */
	@SuppressWarnings("unchecked")
	@ModifyReturnValue(method = "getGraphicsOpts", at = @At("RETURN"), require = 0)
	private static OptionBlock[] pneumono$smoothLighting(OptionBlock[] blocks) {
		if (PneumonoClient.BASELINE) return blocks;
		for (OptionBlock block : blocks) {
			for (Option<?> row : block.options()) {
				if (!(row.getName().getContents() instanceof TranslatableContents name) || !name.getKey().equals("options.ao")) continue;
				((Option<Integer>) row).setValueSupplier(() -> Minecraft.getInstance().options.ambientOcclusion().get() ? Math.max(Initializer.CONFIG.ambientOcclusion, 1) : 0);
				((VideoRow) row).pneumono$read();
			}
		}
		return blocks;
	}
}
