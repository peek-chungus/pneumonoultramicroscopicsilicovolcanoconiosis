package dev.pneumono.client.platform;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pneumono.client.mixin.PostChainAccessor;
import dev.pneumono.client.mixin.PostPassAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.Identifier;

import java.util.List;

/** Runs the shaders in assets/pneumono/post_effect/glass.json. */
public final class GlassPass {
	static final Identifier ID = Identifier.fromNamespaceAndPath("pneumono", "glass");
	private static final String UNIFORM = "Glass";

	/** So many steps need the values: blurring across and down, and the glass itself. */
	private static final int STEPS = 3;
	private static final int VALUES = 24;

	/** Replaces the values from the JSON file. */
	private MappableRingBuffer buffer;
	private CrossFrameResourcePool pool;

	/** The values are in the order of the block in glass.fsh. */
	public void draw(float[] values) {
		Minecraft minecraft = Minecraft.getInstance();
		PostChain chain = minecraft.getShaderManager().getPostChain(ID, LevelTargetBundle.MAIN_TARGETS);
		if (chain == null) throw new IllegalStateException("the shaders for the glass did not load");
		if (buffer == null) {
			buffer = new MappableRingBuffer(() -> "Glass", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, new Std140SizeCalculator().putVec4().putVec4().putVec4().putVec4().putVec4().putVec4().get());
			pool = new CrossFrameResourcePool(3);
		}
		try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer.currentBuffer(), false, true)) {
			Std140Builder out = Std140Builder.intoBuffer(view.data());
			for (int i = 0; i < VALUES; i += 4) out.putVec4(values[i], values[i + 1], values[i + 2], values[i + 3]);
		}
		List<PostPass> passes = ((PostChainAccessor) chain).pneumono$passes();
		GpuBuffer[] fixed = new GpuBuffer[STEPS];
		for (int i = 0; i < STEPS; i++) fixed[i] = ((PostPassAccessor) passes.get(i)).pneumono$uniforms().put(UNIFORM, buffer.currentBuffer());
		try {
			chain.process(minecraft.getMainRenderTarget(), pool);
		} finally {
			// The game frees them together with the effect.
			for (int i = 0; i < STEPS; i++) ((PostPassAccessor) passes.get(i)).pneumono$uniforms().put(UNIFORM, fixed[i]);
		}
		buffer.rotate();
		pool.endFrame();
	}
}
