package dev.pneumono.test.othermod;

import dev.pneumono.test.OtherMod;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Essential draws its menu like this, over what every screen draws. */
@Mixin(Screen.class)
abstract class OtherScreenMixin {
	@Inject(method = {"extractRenderState", "render"}, at = @At("TAIL"))
	private void pneumono$drawOther(CallbackInfo info) {
		OtherMod.DRAWN_OVER.add((Screen) (Object) this);
	}
}
