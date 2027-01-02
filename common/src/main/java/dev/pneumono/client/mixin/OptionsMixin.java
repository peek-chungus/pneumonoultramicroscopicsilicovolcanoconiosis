package dev.pneumono.client.mixin;

import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What a new install starts with: GUI scale 3, as many frames as the computer can draw, and no VSync. Set right before the saved options are
 * read, so whatever a player has in their file wins.
 */
@Mixin(Options.class)
abstract class OptionsMixin {
	@Unique
	private static final int GUI_SCALE = 3, UNLIMITED = 260;
	@Unique
	private boolean pneumono$started;

	@Inject(method = "load", at = @At("HEAD"))
	private void pneumono$startWith(CallbackInfo info) {
		if (pneumono$started || PneumonoClient.BASELINE) return;
		pneumono$started = true;
		Options options = (Options) (Object) this;
		options.guiScale().set(GUI_SCALE);
		options.framerateLimit().set(UNLIMITED);
		options.enableVsync().set(false);
	}
}
