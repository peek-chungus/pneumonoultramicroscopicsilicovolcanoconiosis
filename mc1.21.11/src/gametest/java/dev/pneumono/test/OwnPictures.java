package dev.pneumono.test;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.pneumono.client.vulkan.MapPictures;
import dev.pneumono.test.mixin.MainPictureProbe;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.vulkanmod.render.engine.VkGpuTexture;
import net.vulkanmod.vulkan.Renderer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Random;

/** Draws into pictures in place of the screen, and does with textures what Xaero's World Map does. */
final class OwnPictures {
	private static final int SIZE = 64;
	private static final Identifier WHITE = Identifier.fromNamespaceAndPath("pneumono-gametest", "white");
	private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, YELLOW = 0xFFFFFF00, PINK = 0xFFFF00FF, LIGHT_BLUE = 0xFF00FFFF, NONE = 0;
	private static final List<Read> READS = new ArrayList<>();
	private static RenderTarget own, cleared;

	private OwnPictures() {}

	/** The colors of a picture, row by row as OpenGL has them, so the lowest row comes first. */
	private static final class Read {
		private final GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "colors", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, SIZE * SIZE * 4L);
		private final int[] colors = new int[SIZE * SIZE];
		private boolean done;

		private Read(RenderTarget picture) {
			CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
			encoder.copyTextureToBuffer(picture.getColorTexture(), buffer, 0, () -> {
				try (GpuBuffer.MappedView view = encoder.mapBuffer(buffer, true, false)) {
					for (int i = 0; i < colors.length; i++) colors[i] = view.data().getInt(i * 4);
				}
				buffer.close();
				done = true;
			}, 0);
		}

		/** As 0xAARRGGBB, with y counted from the upper edge. */
		private int at(int x, int y) {
			int abgr = colors[(SIZE - 1 - y) * SIZE + x];
			return abgr & 0xFF00FF00 | (abgr & 255) << 16 | abgr >> 16 & 255;
		}
	}

	static void draw(Minecraft minecraft, List<String> problems) {
		RenderTarget real = minecraft.getMainRenderTarget();
		own = new TextureTarget("own", SIZE, SIZE, true);
		cleared = new TextureTarget("cleared", SIZE, SIZE, true);
		DynamicTexture white = new DynamicTexture("white", 1, 1, false);
		white.getPixels().setPixel(0, 0, 0xFFFFFFFF);
		white.upload();
		minecraft.getTextureManager().register(WHITE, white);
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		RenderSystem.backupProjectionMatrix();
		RenderSystem.getModelViewStack().pushMatrix().identity();
		try (CachedOrthoProjectionMatrixBuffer corners = new CachedOrthoProjectionMatrixBuffer("own", -10, 10, true)) {
			RenderSystem.setProjectionMatrix(corners.getBuffer(SIZE, SIZE), ProjectionType.ORTHOGRAPHIC);
			minecraft.gameRenderer.getLighting().setupFor(Lighting.Entry.ITEMS_FLAT);
			into(minecraft, cleared);
			encoder.clearColorAndDepthTextures(cleared.getColorTexture(), RED, cleared.getDepthTexture(), 1);
			square(RenderTypes.debugQuads(), 0, 0, 16, 0, GREEN, false);

			into(minecraft, own);
			encoder.clearColorAndDepthTextures(own.getColorTexture(), NONE, own.getDepthTexture(), 1);
			square(RenderTypes.debugQuads(), 0, 0, 16, 0, GREEN, false);
			// The part that may be drawn on is counted from the lower edge
			RenderSystem.enableScissorForRenderTypeDraws(16, 48, 8, 16);
			square(RenderTypes.debugQuads(), 16, 0, 32, 0, BLUE, false);
			RenderSystem.disableScissorForRenderTypeDraws();
			encoder.clearColorAndDepthTextures(own.getColorTexture(), RED, own.getDepthTexture(), 1, 48, 48, 16, 16);
			// Only the front of the first two is there, and the other two are lit from the front
			square(RenderTypes.entitySolid(WHITE), 0, 40, 8, 0, YELLOW, false);
			square(RenderTypes.entitySolid(WHITE), 8, 40, 8, 0, YELLOW, true);
			square(RenderTypes.entityCutoutNoCull(WHITE), 16, 40, 8, 0, 0xFFFFFFFF, false);
			square(RenderTypes.entityCutoutNoCull(WHITE), 24, 40, 8, 0, 0xFFFFFFFF, true);
			twiceInOneBuffer();
			// Nothing is drawn into this one afterwards
			encoder.clearColorAndDepthTextures(cleared.getColorTexture(), BLUE, cleared.getDepthTexture(), 1);
		} finally {
			into(minecraft, real);
			RenderSystem.getModelViewStack().popMatrix();
			RenderSystem.restoreProjectionMatrix();
		}
		if (GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE) < 4096) problems.add("a mod that asks how large a texture may be gets " + GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE));
		if (!FabricLoader.getInstance().isModLoaded("vulkanmod")) return;
		encoder.clearDepthTexture(real.getDepthTexture(), 1);
		// The shader mod Beryl does not say what it draws to
		Object main = Renderer.getInstance().getMainPass().getMainFramebuffer();
		if (main != null && Renderer.getInstance().getBoundFramebuffer() != main) problems.add("after a mod drew into a picture, VulkanMod does not clear the depth of the screen");
		GpuTexture small = RenderSystem.getDevice().createTexture("small", GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, 4, 4, 1, 7);
		int levels = ((VkGpuTexture) small).getVulkanImage().mipLevels;
		if (levels != 3) problems.add("a texture of 4x4 has " + levels + " smaller versions");
		small.close();
		// A picture goes that was drawn with the depth of another one
		GpuTexture passing = RenderSystem.getDevice().createTexture("passing", GpuTexture.USAGE_RENDER_ATTACHMENT, TextureFormat.RGBA8, SIZE, SIZE, 1, 1);
		try (passing; GpuTextureView view = RenderSystem.getDevice().createTextureView(passing)) {
			encoder.createRenderPass(() -> "passing", view, OptionalInt.of(RED), own.getDepthTextureView(), OptionalDouble.empty()).close();
		}
		mapPictures(problems);
	}

	private static void into(Minecraft minecraft, RenderTarget picture) {
		((MainPictureProbe) minecraft).pneumono$drawInto(picture);
	}

	private static MeshData corners(RenderType type, int x, int y, int size, float z, int color, boolean fromBehind) {
		BufferBuilder corners = Tesselator.getInstance().begin(type.mode(), type.format());
		for (int i = 0; i < 4; i++) {
			int corner = fromBehind ? 3 - i : i;
			corners.addVertex(x + (corner > 1 ? size : 0), y + (corner == 1 || corner == 2 ? size : 0), z).setColor(color);
			if (type.format().contains(VertexFormatElement.NORMAL)) corners.setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
		}
		return corners.buildOrThrow();
	}

	private static void square(RenderType type, int x, int y, int size, float z, int color, boolean fromBehind) {
		type.draw(corners(type, x, y, size, z, color, fromBehind));
	}

	/** Fills a buffer without a name again right after it was drawn. Both squares have to be there. */
	private static void twiceInOneBuffer() {
		GpuDevice device = RenderSystem.getDevice();
		RenderType type = RenderTypes.debugQuads();
		GpuBuffer buffer = device.createBuffer(null, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, 4L * type.format().getVertexSize());
		GpuBufferSlice place = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrix(), new Vector4f(1, 1, 1, 1), new Vector3f(), new Matrix4f());
		for (int i = 0; i < 2; i++) {
			try (MeshData corners = corners(type, 40 + i * 12, 40 + i * 12, 8, 0, i == 0 ? PINK : LIGHT_BLUE, false)) {
				device.createCommandEncoder().writeToBuffer(buffer.slice(), corners.vertexBuffer());
			}
			RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
			GpuBuffer indices = order.getBuffer(6);
			try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "twice", Minecraft.getInstance().getMainRenderTarget().getColorTextureView(), OptionalInt.empty())) {
				pass.setPipeline(RenderPipelines.DEBUG_QUADS);
				RenderSystem.bindDefaultUniforms(pass);
				pass.setUniform("DynamicTransforms", place);
				pass.setVertexBuffer(0, buffer);
				pass.setIndexBuffer(indices, order.type());
				pass.drawIndexed(0, 0, 6, 1);
			}
		}
		buffer.close();
	}

	/** Colors go to the graphics card and come back the same, twice, because the first time is always right. */
	private static void mapPictures(List<String> problems) {
		GpuDevice device = RenderSystem.getDevice();
		GpuBuffer up = device.createBuffer(null, GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_HINT_CLIENT_STORAGE | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC, SIZE * SIZE * 4L);
		GpuBuffer down = device.createBuffer(null, GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_HINT_CLIENT_STORAGE | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC, SIZE * SIZE * 4L);
		GpuTexture texture = device.createTexture("map", 15, TextureFormat.RGBA8, SIZE, SIZE, 1, 7);
		ByteBuffer colors = MemoryUtil.memAlloc(SIZE * SIZE * 4), file = MemoryUtil.memAlloc(SIZE * SIZE * 4);
		Random random = new Random(1);
		for (int round = 0; round < 3; round++) {
			for (int i = 0; i < colors.capacity(); i += 4) colors.putInt(i, random.nextInt());
			MapPictures.fill(up.slice(), colors);
			MapPictures.upload(up, 0, texture, 0, 0, 0, SIZE, SIZE);
			MapPictures.copy(texture, down, 0);
			try (GpuBuffer.MappedView view = device.createCommandEncoder().mapBuffer(down, true, false)) {
				if (!MapPictures.read(view.data()).equals(colors)) problems.add("a picture of the map comes back changed in round " + round);
			}
		}
		// The map keeps a color as alpha, red, green, blue. For a file it wants the other way round.
		for (int i = 0; i < colors.capacity(); i += 4) colors.putInt(i, 0x11223344);
		MapPictures.upload(colors, texture, SIZE, SIZE);
		MapPictures.makeSmaller(texture);
		MapPictures.download(texture, file);
		if (file.getInt(0) != 0x44332211) problems.add("a color of the map is " + Integer.toHexString(file.getInt(0)) + " in a file");
		MemoryUtil.memFree(colors);
		MemoryUtil.memFree(file);
		texture.close();
		up.close();
		down.close();
	}

	static void read() {
		READS.add(new Read(own));
		READS.add(new Read(cleared));
	}

	static boolean isRead() {
		return READS.stream().allMatch(read -> read.done);
	}

	static void check(List<String> problems) {
		Read picture = READS.getFirst();
		Object[][] places = {
				{"something in the upper left corner", 8, 8, GREEN}, {"an empty lower left corner", 8, 60, NONE},
				{"what is in the part that may be drawn on", 20, 8, BLUE}, {"nothing right of that part", 28, 8, NONE}, {"nothing below that part", 20, 24, NONE},
				{"the cleared part", 56, 8, RED}, {"nothing below the cleared part", 56, 24, NONE},
				{"the front of a face", 4, 44, YELLOW}, {"nothing of the back of a face", 12, 44, NONE},
				{"the first thing drawn with a buffer", 44, 44, PINK}, {"the second thing drawn with that buffer", 56, 56, LIGHT_BLUE}
		};
		for (Object[] place : places) {
			int color = picture.at((int) place[1], (int) place[2]);
			if (!alike(color, (int) place[3])) problems.add(place[0] + " should have the color " + Integer.toHexString((int) place[3]) + " in a picture of a mod, but has " + Integer.toHexString(color));
		}
		int front = picture.at(20, 44) & 255, back = picture.at(28, 44) & 255;
		if (front < back + 20) problems.add("in a picture of a mod, things are lit from behind: the front is " + front + " bright and the back " + back);
		int color = READS.getLast().at(8, 8);
		if (color != BLUE) problems.add("a picture that was only cleared has the color " + Integer.toHexString(color));
		if (FabricLoader.getInstance().isModLoaded("vulkanmod") && ((VkGpuTexture) own.getDepthTexture()).getVulkanImage().getId() == 0) problems.add("closing a picture also takes the depth away that others are drawn with");
		READS.clear();
		own.destroyBuffers();
		cleared.destroyBuffers();
		Minecraft.getInstance().getTextureManager().release(WHITE);
	}

	/** Light makes a color a bit darker. */
	private static boolean alike(int a, int b) {
		for (int shift = 0; shift < 32; shift += 8) if (Math.abs((a >> shift & 255) - (b >> shift & 255)) > 60) return false;
		return true;
	}
}
