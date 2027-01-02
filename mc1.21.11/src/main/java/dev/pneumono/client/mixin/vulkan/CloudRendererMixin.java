package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import dev.pneumono.client.Modules;
import dev.pneumono.client.vulkan.VulkanClouds;
import dev.pneumono.core.QuadTiles;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.vulkanmod.render.VBO;
import net.vulkanmod.render.sky.CloudRenderer;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the clouds on screen a bit longer while {@link VulkanClouds} makes new ones in the background, and draws only those in view. */
@Mixin(value = CloudRenderer.class, remap = false)
abstract class CloudRendererMixin {
	@Shadow private int prevCloudX;
	@Shadow private int prevCloudZ;
	@Shadow private byte prevCloudY;
	@Shadow private CloudStatus prevCloudsType;
	@Shadow private VBO cloudBuffer;
	@Unique private final VulkanClouds pneumono$next = new VulkanClouds();
	@Unique private boolean pneumono$takeNext;
	/** The last ones that were made had no clouds in sight, which happens with resource packs that take them away. */
	@Unique private boolean pneumono$none;
	/** How far the camera may move away from the middle of the clouds on screen. */
	@Unique private int pneumono$margin;
	/** The cloud distance in the settings, or 0 before the first clouds. */
	@Unique private int pneumono$range;
	/** The order of the clouds on screen, or null if VulkanMod draws them its own way. */
	@Unique private QuadTiles pneumono$tiles;
	/** How many groups of them are in view, or -1 if VulkanMod draws all of them. */
	@Unique private int pneumono$inView;

	@Shadow
	public abstract void resetBuffer();

	@Shadow
	private MeshData buildClouds(Tesselator tesselator, int centerCellX, int centerCellZ, double cloudY) {
		throw new AssertionError();
	}

	/**
	 * Runs right after VulkanMod has worked out which cloud the camera is at. It makes new clouds if that is not the one the last
	 * ones were made for, and draws them with an offset, so giving it the old place back is all it takes to keep them.
	 */
	@Inject(method = "renderClouds", at = @At(value = "CONSTANT", args = "doubleValue=-4.0", ordinal = 0), cancellable = true)
	private void pneumono$keepClouds(CallbackInfo info, @Local(name = "centerCellX") LocalIntRef x, @Local(name = "centerCellZ") LocalIntRef z, @Local(name = "centerY") double height) {
		if (!Modules.FEWER_FREEZES.on()) return;
		int range = Minecraft.getInstance().options.cloudRange().get();
		boolean changed = pneumono$range != 0 && pneumono$range != range;
		pneumono$range = range;
		if (changed) {
			// VulkanMod only looks at this setting when it makes clouds, and we have it do that much less often. Here it does so right away.
			resetBuffer();
			return;
		}
		CloudStatus type = Minecraft.getInstance().options.getCloudsType();
		byte side = (byte) (height < -4 ? 0 : height > 0 ? 1 : 2);
		boolean sameFaces = type == prevCloudsType && side == prevCloudY;
		// Clouds seen from below, from inside and from above have other faces. VulkanMod makes them right away when that changes.
		if (!sameFaces && cloudBuffer != null) return;
		if (!sameFaces) {
			pneumono$next.drop();
			pneumono$none = false;
			prevCloudsType = type;
			prevCloudY = side;
		}
		int moved = VulkanClouds.distance(x.get(), z.get(), prevCloudX, prevCloudZ);
		if (moved > pneumono$margin / 2 || cloudBuffer == null && !pneumono$none) {
			if (pneumono$next.readyFor(x.get(), z.get())) {
				x.set(pneumono$next.x());
				z.set(pneumono$next.z());
				pneumono$takeNext = true;
				return;
			}
			int nextX = x.get();
			int nextZ = z.get();
			pneumono$next.start(nextX, nextZ, memory -> buildClouds(memory, nextX, nextZ, height));
		}
		if (cloudBuffer == null || moved > VulkanClouds.WARP) {
			// Right after joining or a warp, where the world is still coming in, clouds can come a few frames later too
			info.cancel();
		} else if (moved <= pneumono$margin) {
			x.set(prevCloudX);
			z.set(prevCloudZ);
		}
	}

	@WrapOperation(method = "renderClouds", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/sky/CloudRenderer;buildClouds"))
	private MeshData pneumono$takeClouds(CloudRenderer renderer, Tesselator memory, int x, int z, double height, Operation<MeshData> make) {
		pneumono$margin = Modules.FEWER_FREEZES.on() ? VulkanClouds.MARGIN : 0;
		VulkanClouds.Made clouds;
		if (pneumono$takeNext) clouds = pneumono$next.take();
		else if (Modules.FEWER_FREEZES.on() || Modules.FAST_DRAWING.on()) clouds = VulkanClouds.Made.of(make.call(renderer, memory, x, z, height));
		else clouds = new VulkanClouds.Made(make.call(renderer, memory, x, z, height), null);
		pneumono$takeNext = false;
		pneumono$tiles = clouds.tiles();
		pneumono$none = clouds.mesh() == null;
		return clouds.mesh();
	}

	@Inject(method = "renderClouds", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/vulkan/VRenderSystem;calculateMVP()V", shift = At.Shift.AFTER))
	private void pneumono$look(CallbackInfo info) {
		boolean ours = pneumono$tiles != null && (Modules.FAST_DRAWING.on() || Modules.FEWER_FREEZES.on());
		pneumono$inView = ours ? VulkanClouds.find(pneumono$tiles) : -1;
	}

	/** Choosing how to draw takes time too, so not if there is nothing to draw. */
	@WrapWithCondition(method = "renderClouds", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/VBO;bind(Lnet/vulkanmod/vulkan/shader/GraphicsPipeline;)V"))
	private boolean pneumono$anyInView(VBO clouds, GraphicsPipeline pipeline) {
		return pneumono$inView != 0;
	}

	@WrapWithCondition(method = "renderClouds", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/VBO;draw()V"))
	private boolean pneumono$drawInView(VBO clouds) {
		if (pneumono$inView > 0) VulkanClouds.draw(clouds, pneumono$tiles, pneumono$inView);
		return pneumono$inView < 0;
	}

	/** Also runs before VulkanMod makes new ones itself, and when the settings change. */
	@Inject(method = "resetBuffer", at = @At("HEAD"))
	private void pneumono$drop(CallbackInfo info) {
		pneumono$next.drop();
		pneumono$none = false;
	}

	/** Makes them reach as far as they would without a margin, from anywhere in it. */
	@ModifyExpressionValue(method = "buildClouds", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;ceil(F)I", remap = true))
	private int pneumono$reachFurther(int clouds) {
		return Modules.FEWER_FREEZES.on() ? clouds + VulkanClouds.MARGIN : clouds;
	}

	/** VulkanMod leaves out sides that face away from the camera. Close to it, both sides are needed. */
	@ModifyConstant(method = "buildClouds", constant = {@Constant(floatValue = 1, ordinal = 2), @Constant(floatValue = 1, ordinal = 3), @Constant(floatValue = -1)})
	private float pneumono$bothSides(float blocks) {
		return Modules.FEWER_FREEZES.on() ? blocks * (1 + 12 * VulkanClouds.MARGIN) : blocks;
	}
}
