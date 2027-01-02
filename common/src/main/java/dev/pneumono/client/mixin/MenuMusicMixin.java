package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The music of {@link dev.pneumono.client.MenuSounds} in place of the game's own in the menus. */
@Mixin(Minecraft.class)
abstract class MenuMusicMixin {
	@ModifyReturnValue(method = "getSituationalMusic", at = @At("RETURN"))
	private Music pneumono$ours(Music music) {
		return Modules.MENU_SOUNDS.instead(music);
	}

	@ModifyReturnValue(method = "getMusicVolume", at = @At("RETURN"))
	private float pneumono$quieter(float volume) {
		return Modules.MENU_SOUNDS.musicStrength(volume);
	}
}
