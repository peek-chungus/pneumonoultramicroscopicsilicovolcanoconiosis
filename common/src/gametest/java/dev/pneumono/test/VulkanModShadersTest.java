package dev.pneumono.test;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Pipelines;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.PauseScreen;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

/** Resource packs with changed shaders, as servers send them, on VulkanMod. */
public final class VulkanModShadersTest implements FabricClientGameTest {
	private static final String TEXT = "shaders/core/rendertype_text.vsh";
	private static final String ITEMS = "shaders/core/rendertype_item_entity_translucent_cull";
	private static final String BLUR = "shaders/post/box_blur.fsh";
	private static final String FOG = "shaders/include/fog.glsl";
	private static final int PINK = 0xFF00FF, BLUE = 0x0000FF, YELLOW = 0xFFFF55, GREEN = 0x00FF00;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || !FabricLoader.getInstance().isModLoaded("vulkanmod")) return;
		String yellow = "if (Color.r > 0.99 && Color.g > 0.99 && Color.b < 0.4) ";
		change(context, "pneumono-pink", TEXT, s -> s.replace("texCoord0 = UV0;", "texCoord0 = UV0; " + yellow + "vertexColor.rgb = vec3(1.0, 0.0, 1.0);"));
		// All of this works on a graphics card, and VulkanMod knows none of it
		change(context, "pneumono-odd", TEXT, s -> "// Blue\n" + s.replace("in vec3 Position;", "/* You may deal in the Software * without / restriction */\nlayout(location = 0) in vec3 Position;")
				.replace("#moj_import <minecraft:projection.glsl>", "layout(std140) uniform Projection { uniform mat4 ProjMat; };")
				.replace("void main() {", "#ifndef PLAIN\nfloat place(in float corner) { return corner; }\n#endif\nvoid main() {")
				.replace("texCoord0 = UV0;", "texCoord0 = UV0; if (place(gl_VertexID - gl_BaseVertex) >= 0f) " + yellow + "vertexColor.rgb = vec3(0f, 0f, 1f);"));
		change(context, "pneumono-broken", TEXT, s -> s.replace("void main() {", "void main() { this is not a shader;"));
		change(context, "pneumono-broken", BLUR, s -> s.replace("void main() {", "void main() { this is not a shader;"));
		// One more thing that the first shader hands to the second
		change(context, "pneumono-items", ITEMS + ".vsh", s -> s.replace("void main() {", "out vec3 paint;\n\nvoid main() {\n    paint = vec3(1.0, 0.0, 1.0);"));
		change(context, "pneumono-items", ITEMS + ".fsh", s -> s.replace("void main() {", "in vec3 paint;\n\nvoid main() {").replace("fragColor = ", "fragColor = vec4(paint, 1.0) + 0.0 * "));
		change(context, "pneumono-fog", FOG, s -> s.replace("return vec4(mix(", "if (sphericalVertexDistance > 4.0) return vec4(0.0, FogColor.a, 0.0, 1.0);\n    return vec4(mix("));
		change(context, "pneumono-broken-fog", FOG, s -> s.replace("return vec4(mix(", "this is not a shader;\n    return vec4(mix("));
		change(context, "pneumono-odd-fog", FOG, s -> s.replace("layout(std140)", "#moj_import <Not a file name>\nlayout(std140)"));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			world.getServer().runCommand("title @a times 0 9999 0");
			world.getServer().runCommand("title @a title {text:\"SHADERS\",color:\"yellow\"}");
			world.getServer().runCommand("item replace entity @a weapon.mainhand with paper");
			context.waitTicks(10);
			check(count(context, "vulkan-shader-none", PINK) == 0, "pink text before there was a pack");

			// Pipelines that were made while the feature was off are made again once
			usePack(context, null);
			// Beryl swaps the pipelines for its own, so next to that they are all made again
			boolean kept = Modules.FEWER_FREEZES.on() && !FabricLoader.getInstance().isModLoaded("beryl");
			Map<RenderPipeline, Object> first = made(context);
			usePack(context, "pneumono-pink");
			int pipelines = pipelines(context);
			if (kept) onlyChanged(first, made(context), TEXT);
			check(count(context, "vulkan-shader-pack", PINK) > 200, "the pack's shader does nothing");
			usePack(context, "pneumono-broken");
			check(count(context, "vulkan-shader-broken", PINK) == 0, "a broken shader leaves the one of the pack before it");
			check(count(context, "vulkan-shader-broken", YELLOW) > 200, "no text with a broken shader");
			context.setScreen(() -> new PauseScreen(true));
			context.waitTicks(10);
			context.takeScreenshot("vulkan-shader-broken-blur");
			context.setScreen(() -> null);
			usePack(context, "pneumono-odd");
			check(count(context, "vulkan-shader-odd", BLUE) > 200, "a shader that VulkanMod does not understand does nothing");
			usePack(context, "pneumono-items");
			check(count(context, "vulkan-shader-items", PINK) > 200, "the pack's shader for items does nothing");
			usePack(context, null);
			check(count(context, "vulkan-shader-removed", PINK) == 0, "the shader stayed after its pack was gone");
			check(pipelines(context) <= pipelines, "old pipelines stay in memory: " + pipelines + " -> " + pipelines(context));
			if (kept) onlyChanged(first, made(context), TEXT, ITEMS + ".vsh");

			// VulkanMod draws the land with shaders of its own, and only the land is in the lower half
			usePack(context, "pneumono-fog");
			check(count(context, "vulkan-shader-fog", GREEN, 0.5) > 50_000, "the pack's fog does nothing to the land");
			for (String broken : new String[] {"pneumono-broken-fog", "pneumono-odd-fog"}) {
				usePack(context, broken);
				check(count(context, "vulkan-shader-broken-fog", YELLOW) > 200, "no text with " + broken);
			}
			usePack(context, null);
			check(count(context, "vulkan-shader-fog-removed", GREEN) == 0, "the fog stayed after its pack was gone");
			check(pipelines(context) <= pipelines, "old pipelines stay in memory: " + pipelines + " -> " + pipelines(context));

			Modules.FEWER_FREEZES.enabled.set(false);
			int translated = translated();
			usePack(context, null);
			Modules.FEWER_FREEZES.enabled.reset();
			translated = translated() - translated;
			check(translated > 100, "the shaders are translated again on every reload: only " + translated + " were kept");
			context.waitFor(mc -> Files.exists(FabricLoader.getInstance().getGameDir().resolve(".pneumono/vulkan-shaders.bin")), 200);
		}
	}

	/** What VulkanMod draws with, for each of the game's own pipelines. By name, because 26.4.1 has them in another place. */
	private static Map<RenderPipeline, Object> made(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			Map<RenderPipeline, Object> all = new IdentityHashMap<>();
			try {
				Object types = Class.forName("net.minecraft.client.renderer.RenderPipelines").getMethod("getStaticPipelines").invoke(null);
				for (Object type : (Iterable<?>) types) all.put((RenderPipeline) type, type.getClass().getMethod("getPipeline").invoke(type));
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			return all;
		});
	}

	/** Loading a resource pack leaves everything as it was, except for what the pack changes. */
	private static void onlyChanged(Map<RenderPipeline, Object> before, Map<RenderPipeline, Object> after, String... shaders) {
		int same = 0;
		for (RenderPipeline type : before.keySet()) {
			boolean changed;
			try {
				String shader = type.getClass().getMethod("getVertexShader").invoke(type).toString().replace("minecraft:", "shaders/") + ".vsh";
				changed = List.of(shaders).contains(shader);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			if (before.get(type) == after.get(type)) {
				same++;
				check(!changed, type.getLocation() + " still has its old shader");
			} else {
				check(changed, type.getLocation() + " was made again, although its shaders are the same");
			}
		}
		check(same > 50, "only " + same + " pipelines");
	}

	/** How often a kept shader was used. By name, because 26.4.1 does not have this. */
	private static int translated() {
		try {
			return (int) Class.forName("dev.pneumono.client.start.CompiledShaders").getMethod("reused").invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void change(ClientGameTestContext context, String pack, String shader, UnaryOperator<String> change) {
		String original = Packs.read(context, shader), changed = change.apply(original);
		check(!changed.equals(original), shader + " looks different now, so this test has to change");
		Packs.write(pack, shader, changed);
	}

	private static void usePack(ClientGameTestContext context, String name) {
		Packs.use(context, name);
		check(name == null || context.computeOnClient(mc -> mc.getResourcePackRepository().getSelectedIds().contains("file/" + name)), "the game threw out " + name + ", and with it all other packs");
		// The loading screen fades out, and VulkanMod frees old pipelines a few frames later
		context.waitTicks(60);
		// Those for blur and outlines are made when the game runs smoothly, which takes longer on a busy computer
		context.waitFor(mc -> Pipelines.done(), 1200);
	}

	private static int count(ClientGameTestContext context, String name, int color) {
		return count(context, name, color, 0);
	}

	/**
	 * How many dots of a new picture have this color.
	 *
	 * @param from what part of the picture to leave out, from the top
	 */
	private static int count(ClientGameTestContext context, String name, int color, double from) {
		try {
			BufferedImage image = ImageIO.read(context.takeScreenshot(name).toFile());
			int top = (int) (image.getHeight() * from), count = 0;
			for (int rgb : image.getRGB(0, top, image.getWidth(), image.getHeight() - top, null, 0, image.getWidth())) {
				if (near(rgb >> 16, color >> 16) && near(rgb >> 8, color >> 8) && near(rgb, color)) count++;
			}
			return count;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static boolean near(int a, int b) {
		return Math.abs((a & 255) - (b & 255)) < 15;
	}

	private static int pipelines(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			try {
				Field all = Class.forName("net.vulkanmod.vulkan.shader.Pipeline").getDeclaredField("PIPELINES");
				all.setAccessible(true);
				return ((List<?>) all.get(null)).size();
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("VulkanMod changed inside, so check that its shader fix is still needed and still works", e);
			}
		});
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
