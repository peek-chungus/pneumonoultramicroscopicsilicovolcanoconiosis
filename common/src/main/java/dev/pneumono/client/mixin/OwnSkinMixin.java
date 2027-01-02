package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.GameProfile;
import dev.pneumono.client.Modules;
import dev.pneumono.client.skin.OwnSkin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** After the player changed their skin, they see it at once, also in the world that they are in. */
@Mixin(PlayerInfo.class)
abstract class OwnSkinMixin {
	@Shadow @Final private GameProfile profile;

	@ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
	private PlayerSkin pneumono$own(PlayerSkin skin) {
		return Modules.SKINS.on() && Minecraft.getInstance().isLocalPlayer(profile.id()) ? OwnSkin.replace(skin) : skin;
	}
}
