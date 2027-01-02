package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import dev.pneumono.client.Modules;
import dev.pneumono.client.shots.PictureReader;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.File;
import java.util.function.Consumer;

/** Only the key for screenshots uses these methods, or with a smaller size. Pictures for world icons and tests are taken with others. */
@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
	@WrapMethod(method = "grab(Ljava/io/File;Lcom/mojang/blaze3d/pipeline/RenderTarget;Ljava/util/function/Consumer;)V")
	private static void pneumono$popup(File folder, RenderTarget target, Consumer<Component> say, Operation<Void> grab) {
		Modules.SCREENSHOTS.take(say, message -> grab.call(folder, target, message));
	}

	/** What gets the picture only finds a name for the file and writes it on another thread, so it does not need the render thread. */
	@WrapOperation(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Screenshot;takeScreenshot(Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V"))
	private static void pneumono$noFreeze(RenderTarget target, int smaller, Consumer<NativeImage> save, Operation<Void> take) {
		if (smaller != 1 || !PictureReader.read(target, save)) take.call(target, smaller, save);
	}
}
