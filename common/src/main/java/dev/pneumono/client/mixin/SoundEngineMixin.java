package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
	@Unique private static final long pneumono$PAUSE = 10_000_000;

	@Unique private long pneumono$told;

	/** Explosions without a sound, in {@link dev.pneumono.client.ClearView}. */
	@Inject(method = "play", at = @At("HEAD"), cancellable = true)
	private void pneumono$noExplosion(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> info) {
		if (Modules.CLEAR_VIEW.silences(sound)) info.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
	}

	/** Another click in the menus, in {@link dev.pneumono.client.MenuSounds}. */
	@ModifyVariable(method = "play", at = @At("HEAD"), argsOnly = true)
	private SoundInstance pneumono$otherClick(SoundInstance sound) {
		return Modules.MENU_SOUNDS.instead(sound);
	}

	/** The game wakes its sound thread in every frame to tell it where your ears are. The sound itself is only mixed about a hundred times a second. */
	@Inject(method = "updateSource", at = @At("HEAD"), cancellable = true)
	private void pneumono$notInEveryFrame(CallbackInfo info) {
		long now = System.nanoTime();
		if (now - pneumono$told < pneumono$PAUSE && Modules.FAST_DRAWING.on()) info.cancel();
		else pneumono$told = now;
	}
}
