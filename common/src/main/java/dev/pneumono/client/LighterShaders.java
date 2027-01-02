package dev.pneumono.client;

import dev.pneumono.core.FilterShader;

import java.util.concurrent.atomic.AtomicInteger;

/** Changes the shaders for blocks while the game or a mod loads them, so that the graphics card does less for the same picture. */
public final class LighterShaders {
	/** How many were changed, for the tests. */
	public static final AtomicInteger CHANGED = new AtomicInteger();

	private LighterShaders() {}

	/** Switching the feature on or off counts from the next time that the shaders load, because nobody can see the difference. VulkanMod loads its own once per start. */
	public static String lighter(String shader) {
		if (shader == null || PneumonoClient.BASELINE || !Modules.FAST_DRAWING.on()) return shader;
		String lighter = FilterShader.lighter(shader);
		if (!lighter.equals(shader)) CHANGED.incrementAndGet();
		return lighter;
	}
}
