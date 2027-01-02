package dev.pneumono.client.mods;

import com.deathmotion.marlowcrystal.MarlowCrystal;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** The switch for Marlow's Crystal Optimizer. {@code MarlowFabricMixin} and {@code MarlowSessionMixin} ask it. */
public final class CrystalOptimizer extends OtherMod {
	public final AnnouncedMod servers = new AnnouncedMod();

	CrystalOptimizer() {
		super("crystal_optimizer", "Crystal optimizer", "Takes a crystal away the moment you hit it, so you can place the next one without waiting for the server. "
				+ "Servers can see that you have it. Made by the mod Marlow's Crystal Optimizer", Category.GAMEPLAY, "marlowcrystal");
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		servers.set(on());
		if (on() && AnnouncedMod.onServer(mc)) Marlow.hello(mc);
	}

	/** Only there with the mod. */
	private static final class Marlow {
		/** What the mod tells a server while joining it. */
		static void hello(Minecraft mc) {
			MarlowCrystal.get().serverSession().joined(mc, ClientPlayNetworking::send);
		}
	}
}
