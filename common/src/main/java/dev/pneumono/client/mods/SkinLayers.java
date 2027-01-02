package dev.pneumono.client.mods;

import dev.tr7zw.skinlayers.SkullRendererCache;
import dev.tr7zw.skinlayers.accessor.SkullSettings;
import dev.tr7zw.skinlayers.config.ConfigScreenProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** The switch for 3D Skin Layers. {@code SkinLayersMixin} asks it before that mod makes anything. */
public final class SkinLayers extends OtherMod {
	SkinLayers() {
		super("skin_layers", "3D skins", "The outer layer of skins, like hats and jackets, stands out from the body. Made by the mod 3D Skin Layers", Category.VISUAL, "skinlayers3d");
	}

	@Override
	public Screen screen(Screen parent) {
		return Heads.settings(parent);
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		if (!first) Heads.forget(mc);
	}

	/** Only there with the mod. */
	private static final class Heads {
		static Screen settings(Screen parent) {
			return ConfigScreenProvider.createConfigScreen(parent);
		}

		/** Players are asked about in every frame, but heads keep what they got when they were first seen. */
		static void forget(Minecraft mc) {
			SkullRendererCache.clearCache();
			SkullRendererCache.lastSkull = null;
			SkullRendererCache.renderNext = false;
			if (mc.level == null || mc.player == null) return;
			ChunkPos middle = mc.player.chunkPosition();
			int far = mc.options.getEffectiveRenderDistance() + 1;
			ChunkPos.rangeClosed(middle, far).forEach(pos -> {
				LevelChunk chunk = mc.level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getMinBlockX()), SectionPos.blockToSectionCoord(pos.getMinBlockZ()));
				if (chunk == null) return;
				chunk.getBlockEntities().values().forEach(block -> {
					if (block instanceof SkullSettings head) {
						head.setupHeadLayers(null);
						head.setInitialized(false);
					}
				});
			});
		}
	}
}
