package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import dev.pneumono.client.cosmetics.CosmeticsLayer;
import dev.pneumono.client.TickCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
	@SuppressWarnings("unchecked")
	@Inject(method = "<init>", at = @At("TAIL"))
	private void pneumono$cosmetics(CallbackInfo info) {
		((LivingEntityRendererAccess) this).pneumono$addLayer(new CosmeticsLayer((RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) this));
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void pneumono$cape(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo info) {
		if (Modules.CAPES.on() && entity == Minecraft.getInstance().player) {
			state.skin = Modules.CAPES.dress(state.skin, state.showCape);
			state.showCape = true;
		}
	}

	/** Often the health, on servers that show it. */
	@WrapOperation(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/ClientAvatarEntity;belowNameDisplay()Lnet/minecraft/network/chat/Component;"), require = 0)
	private Component pneumono$belowName(ClientAvatarEntity avatar, Operation<Component> make) {
		return TickCache.get(TickCache.Kind.BELOW_NAME, avatar, () -> make.call(avatar));
	}
}
