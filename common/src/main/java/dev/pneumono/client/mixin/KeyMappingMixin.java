package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Some mods, such as EntityCulling, never tell the game about their group of keys. It then comes before Movement in the Controls, and not after the game's own groups. */
@Mixin(KeyMapping.class)
abstract class KeyMappingMixin {
	@ModifyExpressionValue(method = "compareTo(Lnet/minecraft/client/KeyMapping;)I", at = @At(value = "INVOKE", target = "Ljava/util/List;indexOf(Ljava/lang/Object;)I"))
	private int pneumono$unknownGroupsLast(int place) {
		return place < 0 && !PneumonoClient.BASELINE ? Integer.MAX_VALUE : place;
	}
}
