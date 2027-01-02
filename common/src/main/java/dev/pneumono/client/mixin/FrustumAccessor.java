package dev.pneumono.client.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Frustum.class)
public interface FrustumAccessor {
	@Accessor("matrix")
	Matrix4f pneumono$matrix();

	@Accessor("intersection")
	FrustumIntersection pneumono$sides();
}
