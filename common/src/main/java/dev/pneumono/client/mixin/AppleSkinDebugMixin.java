package dev.pneumono.client.mixin;

import dev.pneumono.client.AppleSkinSwitch;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import squeek.appleskin.client.DebugInfoHudEntry;

/** Players can add AppleSkin's food numbers to F3 in the game's own options. It asks nobody before it shows those, unlike everything in {@link AppleSkinSwitch}. */
@Pseudo
@Mixin(DebugInfoHudEntry.class)
abstract class AppleSkinDebugMixin {
	@Inject(method = "display", at = @At("HEAD"), cancellable = true, require = 0)
	private void pneumono$unlessOff(DebugScreenDisplayer lines, Level level, LevelChunk client, LevelChunk server, CallbackInfo info) {
		if (AppleSkinSwitch.off()) info.cancel();
	}
}
