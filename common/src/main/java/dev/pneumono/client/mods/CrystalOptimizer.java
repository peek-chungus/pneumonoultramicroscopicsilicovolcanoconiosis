package dev.pneumono.client.mods;

import com.deathmotion.marlowcrystal.MarlowCrystal;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** The switch for Marlow's Crystal Optimizer. {@code MarlowFabricMixin} and {@code MarlowSessionMixin} ask it. */
public final class CrystalOptimizer extends OtherMod {
	public final AnnouncedMod servers = new AnnouncedMod();
	/** The mod's own page with this needs another mod, which our packs don't have. The rest of it is only about updates. */
	private final Setting.Bool keep = add(new Setting.Bool("keep", "Show a hit crystal until the server removes it", false));

	CrystalOptimizer() {
		super("crystal_optimizer", "Crystal optimizer", "Takes a crystal away the moment you hit it, so you can place the next one without waiting for the server. "
				+ "Servers can see that you have it. Made by the mod Marlow's Crystal Optimizer", Category.GAMEPLAY, "marlowcrystal");
	}

	@Override
	public void tick(Minecraft mc) {
		super.tick(mc);
		if (loaded && !PneumonoClient.BASELINE) Marlow.keep(keep);
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		servers.set(on());
		if (on() && AnnouncedMod.onServer(mc)) Marlow.hello(mc);
	}

	/** Only there with the mod. */
	private static final class Marlow {
		/** What the mod had the last time. Null before the first tick. */
		private static Boolean last;

		/** Ours is used at the start, and then the one changed last. */
		static void keep(Setting.Bool keep) {
			var settings = MarlowCrystal.get().settings();
			if (last != null && settings.isKeepRender() != last) keep.set(!last);
			last = keep.get();
			if (settings.isKeepRender() != last) settings.setKeepRender(last);
		}

		/** What the mod tells a server while joining it. */
		static void hello(Minecraft mc) {
			MarlowCrystal.get().serverSession().joined(mc, ClientPlayNetworking::send);
		}
	}
}
