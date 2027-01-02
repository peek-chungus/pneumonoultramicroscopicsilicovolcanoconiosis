package dev.pneumono.client.visual;

import dev.pneumono.client.Modules;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.fog.FogData;

/**
 * Takes away the fog of open air: at the edge of the view, in the Nether, in rain and from bosses. Water, lava, powder snow, Blindness
 * and Darkness keep theirs, because that is part of the game and not only its look. The fog editor goes first while it is on.
 * The game also draws no sky while a boss makes fog, which stays so.
 */
public final class NoFog extends Module {
	/** In blocks. Further than anything is drawn, and still exact enough for the shaders to count with. */
	private static final float FAR = 1_000_000;
	/** Sodium leaves out the land behind fog. Everything else draws it anyway. */
	private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

	/** Where the fog of a boss is complete. */
	public static final float BOSS = 96;

	/** Fog that hides land the game would otherwise draw. */
	public final Setting.Bool thick = new Setting.Bool("thick", "In the Nether and boss fights too (costs FPS)", !SODIUM);

	public NoFog() {
		super("no_fog", "No fog", SODIUM ? "Removes fog in the distance and in rain. For the Nether, see its settings. Fog in water, in lava and from Blindness stays"
				: "Removes fog in the distance, in the Nether and in rain. Fog in water, in lava and from Blindness stays", Category.VISUAL, true);
		if (SODIUM) add(thick);
	}

	/** Whether open air loses fog that would be complete after this many blocks. */
	public boolean removes(float end, float renderDistance) {
		return on() && !Modules.FOG.on() && (end >= renderDistance || thick.get());
	}

	/** The sky and the clouds fade out with distances of their own, which make the horizon. Those stay. */
	public void apply(FogData fog, float renderDistance) {
		if (!removes(fog.environmentalEnd, renderDistance)) return;
		fog.environmentalStart = FAR;
		fog.environmentalEnd = 2 * FAR;
	}

	/** Where the fog at the edge of the view starts or ends. The game only works that out after everything else, and for every kind of fog. */
	public float edge(FogData fog, float normal) {
		return on() && fog.environmentalStart == FAR ? fog.environmentalStart + normal : normal;
	}
}
