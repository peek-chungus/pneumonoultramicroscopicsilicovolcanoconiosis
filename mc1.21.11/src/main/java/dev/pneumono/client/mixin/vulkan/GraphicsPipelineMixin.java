package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pneumono.client.vulkan.ModPictures;
import dev.pneumono.client.vulkan.VulkanPipelines;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.PipelineState;
import org.lwjgl.vulkan.VK10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets {@link VulkanPipelines} make and hand in pipelines. */
@Mixin(value = GraphicsPipeline.class, remap = false)
abstract class GraphicsPipelineMixin implements VulkanPipelines.Access {
	@Shadow @Final private Object2LongMap<PipelineState> graphicsPipelines;
	@Unique private final Object pneumono$lock = new Object();
	@Unique private boolean pneumono$freed;
	@Unique private String pneumono$vertex;
	@Unique private String pneumono$fragment;

	@Shadow
	private long createGraphicsPipeline(PipelineState state) {
		throw new AssertionError();
	}

	@Override
	public boolean pneumono$has(PipelineState state) {
		return graphicsPipelines.containsKey(state);
	}

	@Override
	public void pneumono$put(PipelineState state, long handle) {
		graphicsPipelines.put(state, handle);
	}

	@Override
	public long pneumono$make(PipelineState state) {
		synchronized (pneumono$lock) {
			return pneumono$freed ? 0 : createGraphicsPipeline(state);
		}
	}

	@Override
	public boolean pneumono$freed() {
		return pneumono$freed;
	}

	@Override
	public void pneumono$setMadeFrom(String vertex, String fragment) {
		pneumono$vertex = vertex;
		pneumono$fragment = fragment;
	}

	@Override
	public boolean pneumono$isMadeFrom(String vertex, String fragment) {
		return vertex != null && vertex.equals(pneumono$vertex) && fragment != null && fragment.equals(pneumono$fragment);
	}

	/** Waits if a pipeline is being made from the shaders that are about to go. */
	@Inject(method = "cleanUp", at = @At("HEAD"))
	private void pneumono$free(CallbackInfo info) {
		synchronized (pneumono$lock) {
			pneumono$freed = true;
		}
	}

	@ModifyArg(method = "createGraphicsPipeline", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkPipelineRasterizationStateCreateInfo;frontFace(I)Lorg/lwjgl/vulkan/VkPipelineRasterizationStateCreateInfo;"))
	private int pneumono$front(int front, @Local(argsOnly = true) PipelineState state) {
		return ((ModPictures.Rows) state).pneumono$fromBottom() ? VK10.VK_FRONT_FACE_CLOCKWISE : front;
	}

	@Inject(method = "createGraphicsPipeline", at = @At("HEAD"))
	private void pneumono$count(PipelineState state, CallbackInfoReturnable<Long> info) {
		if (RenderSystem.isOnRenderThread()) VulkanPipelines.madeWhileDrawing(((GraphicsPipeline) (Object) this).name);
	}
}
