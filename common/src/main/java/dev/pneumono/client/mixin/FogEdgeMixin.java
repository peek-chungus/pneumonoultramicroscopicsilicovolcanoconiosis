package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The fog that hides where the loaded land ends. */
@Mixin(FogRenderer.class)
abstract class FogEdgeMixin {
	@WrapOperation(method = "setupFog", at = {
			@At(value = "FIELD", target = "Lnet/minecraft/client/renderer/fog/FogData;renderDistanceStart:F", opcode = Opcodes.PUTFIELD),
			@At(value = "FIELD", target = "Lnet/minecraft/client/renderer/fog/FogData;renderDistanceEnd:F", opcode = Opcodes.PUTFIELD)})
	private void pneumono$noFog(FogData fog, float distance, Operation<Void> set) {
		set.call(fog, Modules.NO_FOG.edge(fog, distance));
	}
}
