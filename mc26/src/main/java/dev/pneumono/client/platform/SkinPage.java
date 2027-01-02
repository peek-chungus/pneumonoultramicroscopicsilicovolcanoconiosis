package dev.pneumono.client.platform;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pneumono.client.Skins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;

/** A big picture with room for many players and heads, see {@link Skins}. */
public final class SkinPage {
	private static final int SIDE = 1024, ROW = SIDE / Skins.SIDE;
	public static final int PLACES = ROW * ROW;

	private final TextureResources resources;
	/** The same shader as the game uses for players. It only doesn't mix the colors with what is behind. */
	private final RenderType type;

	public SkinPage(int number) {
		Identifier name = Identifier.fromNamespaceAndPath("pneumono", "skins/" + number);
		try (NativeImage empty = new NativeImage(SIDE, SIDE, true)) {
			resources = TextureResources.from2dImage(name::toString, empty);
			Minecraft.getInstance().getTextureManager().registerProvider(name, new ExternalTextureProvider(resources));
		}
		type = RenderTypes.entityCutout(name);
	}

	public Place place(int i) {
		return new Place(this, i % ROW * Skins.SIDE, i / ROW * Skins.SIDE);
	}

	public void close() {
		resources.close();
	}

	/** One player or head in it. */
	public record Place(SkinPage page, int x, int y) implements UvMapping {
		public RenderType type() {
			return page.type;
		}

		public void write(NativeImage image) {
			image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), page.resources.texture(), 0, 0, x, y);
		}

		@Override
		public float getU(float at) {
			return (x + at * Skins.SIDE) / SIDE;
		}

		@Override
		public float getV(float at) {
			return (y + at * Skins.SIDE) / SIDE;
		}
	}
}
