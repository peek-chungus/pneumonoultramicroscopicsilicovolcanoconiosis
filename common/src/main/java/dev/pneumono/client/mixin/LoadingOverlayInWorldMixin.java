package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import dev.pneumono.client.ReloadStep;
import dev.pneumono.client.platform.Game;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.function.Consumer;

/** What a loading screen has to do in another way when the player sees the world behind it, see {@link dev.pneumono.client.KeepPlaying}. */
@Mixin(LoadingOverlay.class)
abstract class LoadingOverlayInWorldMixin {
	@Unique private boolean pneumono$landIsNew;

	/**
	 * Land that was drawn before shows pieces of wrong textures as soon as the new ones are there. The game starts over with it when the
	 * loading screen goes away, up to a second later. This does it at once.
	 */
	@Inject(method = "<init>", at = @At("TAIL"))
	private void pneumono$newLand(Minecraft minecraft, ReloadInstance reload, Consumer<Optional<Throwable>> onFinish, boolean fadeIn, CallbackInfo info) {
		reload.done().thenRunAsync(() -> {
			if (!Modules.KEEP_PLAYING.seeThrough((Overlay) (Object) this)) return;
			Game.redrawLand();
			pneumono$landIsNew = true;
		}, ReloadStep.on(minecraft));
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V", ordinal = 0))
	private void pneumono$onlyOnce(Consumer<Object> onFinish, Object noError, Operation<Void> finish) {
		Modules.KEEP_PLAYING.landIsNew(pneumono$landIsNew);
		try {
			finish.call(onFinish, noError);
		} finally {
			Modules.KEEP_PLAYING.landIsNew(false);
		}
	}

	/** The open screen starts over, for texts that have another size now. Someone may be typing there, and only a new size keeps that. */
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;init(II)V"))
	private void pneumono$keepTyped(Screen screen, int width, int height, Operation<Void> init) {
		if (Modules.KEEP_PLAYING.seeThrough((Overlay) (Object) this)) screen.resize(width, height);
		else init.call(screen, width, height);
	}
}
