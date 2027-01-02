package dev.pneumono.client.visual;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Locale;

/** Puts one of the client's own capes on the player, on this screen only. Nothing about it is sent anywhere. */
public final class Capes extends Module {
	public enum Design {
		VOLCANO, CRYSTAL, AURORA, MIDNIGHT, EMBER, FROST;

		public final String label = name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
	}

	/** Pictures of a moving cape, made by tools/cape_frames.py. The last one leads back to the first. */
	public static final int FRAMES = 32;
	private static final long FRAME_NANOS = 1_000_000_000L / 12;
	private static final ClientAsset.Texture PLAIN_ELYTRA = new ClientAsset.ResourceTexture(Identifier.withDefaultNamespace("entity/equipment/wings/elytra"));

	public final Setting.Choice<Design> design = add(new Setting.Choice<>("design", "Design", Design.VOLCANO));
	public final Setting.Bool elytra = add(new Setting.Bool("elytra", "Also on elytra", true));
	public final Setting.Bool animated = add(new Setting.Bool("animated", "Animated", true));

	private final ClientAsset.Texture[] textures = new ClientAsset.Texture[Design.values().length];
	/** The game reads each picture when it is first shown, and keeps it. */
	private final ClientAsset.Texture[][] moving = new ClientAsset.Texture[Design.values().length][];
	private PlayerSkin lastSkin;
	private ClientAsset.Texture lastCape;
	private boolean lastElytra;
	private boolean lastShown;
	private PlayerSkin result;

	public Capes() {
		super("capes", "Capes", "Wear a client cape, moving or still. Only you can see it", Category.VISUAL, false);
		for (Design d : Design.values()) {
			textures[d.ordinal()] = texture(d, "");
		}
	}

	private static ClientAsset.Texture texture(Design design, String frame) {
		return new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("pneumono", "cape/" + design.name().toLowerCase(Locale.ROOT) + frame));
	}

	/** What the cape looks like right now. */
	private ClientAsset.Texture now(Design design) {
		if (!animated.get()) return textures[design.ordinal()];
		ClientAsset.Texture[] frames = moving[design.ordinal()];
		if (frames == null) {
			frames = new ClientAsset.Texture[FRAMES];
			for (int i = 0; i < FRAMES; i++) frames[i] = texture(design, "/" + i);
			moving[design.ordinal()] = frames;
		}
		return frames[(int) Math.floorMod(System.nanoTime() / FRAME_NANOS, (long) FRAMES)];
	}

	/** The side of the cape that others see, in front of the menu. It is 10 by 16 cells of the picture. */
	public void drawPreview(Draw draw, Design design, int x, int y, int cell) {
		draw.picture(now(design).texturePath(), x, y, 10 * cell, 16 * cell, 1, 1, 10, 16, 64, 32);
	}

	/**
	 * The player's skin with the chosen cape. The last answer is kept, because this runs every frame and a moving cape changes only 12 times a second.
	 * @param ownShown whether the player shows the cape of their account, which the game then also puts on the elytra
	 */
	public PlayerSkin dress(PlayerSkin skin, boolean ownShown) {
		if (skin == result) skin = lastSkin;
		ClientAsset.Texture cape = now(design.get());
		if (!skin.equals(lastSkin) || cape != lastCape || elytra.get() != lastElytra || ownShown != lastShown) {
			lastSkin = skin;
			lastShown = ownShown;
			lastCape = cape;
			lastElytra = elytra.get();
			ClientAsset.Texture wings = lastElytra ? cape : skin.elytra() != null ? skin.elytra() : ownShown && skin.cape() != null ? skin.cape() : PLAIN_ELYTRA;
			result = new PlayerSkin(skin.body(), cape, wings, skin.model(), skin.secure());
		}
		return result;
	}
}
