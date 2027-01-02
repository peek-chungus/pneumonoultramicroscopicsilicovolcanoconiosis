package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Frames;
import dev.pneumono.client.Modules;
import dev.pneumono.client.WideView;
import dev.pneumono.client.vulkan.Rebuilds;
import dev.pneumono.core.FrameBudget;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.build.RenderRegionBuilder;
import net.vulkanmod.render.chunk.build.task.TaskDispatcher;
import net.vulkanmod.render.chunk.graph.SectionGraph;
import net.vulkanmod.render.chunk.util.ResettableQueue;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Before a part of the world can be drawn again in the background, the render thread has to copy its blocks. VulkanMod does that
 * for every changed part in the same frame, and a new row of chunks changes a hundred. This does the nearest ones first and the
 * rest in the next frames. How they get there without a new search: see {@link Rebuilds}.
 */
@Mixin(value = SectionGraph.class, remap = false)
abstract class SectionGraphMixin implements Rebuilds {
	@Shadow @Final private ResettableQueue<RenderSection> rebuildQueue;
	@Shadow private short lastFrame;
	@Unique private final FrameBudget pneumono$budget = new FrameBudget(4, 500_000, 10_000_000);
	@Unique private final Set<RenderSection> pneumono$waiting = new LinkedHashSet<>();
	@Unique private boolean pneumono$later, pneumono$newLand;
	/** When the last search began and ended. */
	@Unique private long pneumono$began, pneumono$ended;

	@Shadow
	private void scheduleRebuilds() {
		throw new AssertionError();
	}

	/** The search finds all that wait by itself, the nearest ones first. */
	@Inject(method = "update", at = @At("HEAD"))
	private void pneumono$findAll(CallbackInfo info) {
		pneumono$waiting.clear();
		pneumono$newLand = false;
		pneumono$began = System.nanoTime();
	}

	@Inject(method = "update", at = @At("RETURN"))
	private void pneumono$found(CallbackInfo info) {
		pneumono$ended = System.nanoTime();
	}

	@Inject(method = "scheduleRebuilds", at = @At("HEAD"))
	private void pneumono$start(CallbackInfo info) {
		pneumono$budget.start(System.nanoTime(), Frames.length());
	}

	/** What the player changes always goes at once. */
	@WrapOperation(method = "scheduleRebuilds", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/RenderSection;rebuildChunkAsync"))
	private boolean pneumono$whileThereIsTime(RenderSection section, TaskDispatcher builders, RenderRegionBuilder copier, Vector3d camera, Operation<Boolean> rebuild) {
		pneumono$later = Modules.FEWER_FREEZES.spreads() && !section.isDirtyFromPlayer() && !pneumono$budget.allows(System.nanoTime());
		return !pneumono$later && rebuild.call(section, builders, copier, camera);
	}

	/** A part that has to wait stays marked as changed, and is looked at again in the next frame. */
	@WrapWithCondition(method = "scheduleRebuilds", at = @At(value = "INVOKE", target = "Lnet/vulkanmod/render/chunk/RenderSection;setNotDirty()V"))
	private boolean pneumono$keepForLater(RenderSection section) {
		if (pneumono$later) {
			if (WideView.on()) pneumono$waiting.add(section);
			else WorldRenderer.getInstance().scheduleGraphUpdate();
		}
		return !pneumono$later;
	}

	@Override
	public void pneumono$marked(RenderSection section) {
		if (pneumono$found(section)) pneumono$waiting.add(section);
	}

	@Override
	public void pneumono$withoutSearch() {
		if (pneumono$waiting.isEmpty()) return;
		rebuildQueue.clear();
		rebuildQueue.ensureCapacity(pneumono$waiting.size());
		for (RenderSection section : pneumono$waiting) {
			if (section.isDirty()) rebuildQueue.add(section);
		}
		pneumono$waiting.clear();
		scheduleRebuilds();
	}

	@Override
	public boolean pneumono$waiting() {
		return pneumono$newLand || !pneumono$waiting.isEmpty();
	}

	@Override
	public void pneumono$newLand() {
		pneumono$newLand = true;
	}

	@Override
	public boolean pneumono$lookBehind() {
		return pneumono$newLand && System.nanoTime() - pneumono$ended >= 4 * (pneumono$ended - pneumono$began);
	}

	@Override
	public boolean pneumono$found(RenderSection section) {
		return section.getLastFrame() == lastFrame;
	}
}
