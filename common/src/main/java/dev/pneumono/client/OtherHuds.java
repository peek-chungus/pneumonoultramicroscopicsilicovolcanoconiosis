package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;

/**
 * Finds out whether other mods add to the HUD, by the names of the classes that do. Minimaps for example put markers on
 * it that stick to places in the world.
 */
public final class OtherHuds {
	/** These only change how the game's own HUD looks or is drawn. */
	private static final String[] HARMLESS = {"net.minecraft.", "net.fabricmc.", "dev.pneumono.", "net.raphimc.immediatelyfast.", "net.caffeinemc.", "net.vulkanmod.", "net.irisshaders.",
			// Draws on the hunger bar and the hearts, and only with what changes once per tick.
			"squeek.appleskin.",
			// Draws slots like those of the hotbar. The little jumps of its warning come once per tick then.
			"ru.berdinskiybear.armorhud.",
			// Totems above the hotbar, and times on the icons of potions. Both change once per tick.
			"net.uku3lig.totemcounter.", "se.icus.mag.statuseffecttimer.",
			// Colors a shield in the hotbar, which also changes once per tick.
			"walksy.shieldstatus.",
			// Has a place for HUD parts of Walksy's mods. The ones in our packs have none. For its popups see WalksyPopupsMixin.
			"main.walksy.lib."};
	private static Boolean found;

	private OtherHuds() {}

	/** Looks once, when the first HUD is drawn. All mods have added theirs by then. */
	static boolean found() {
		if (found == null) {
			Set<String> others = look();
			found = !others.isEmpty();
			if (found) PneumonoClient.LOGGER.info("Other mods add to the HUD, so it is worked out for every frame: {}", others);
		}
		return found;
	}

	/** Something was on the HUD although the game did not work out a new one, so another mod adds it in a way that {@link #look} doesn't see. */
	public static void foundLate() {
		found = true;
		PneumonoClient.LOGGER.info("Another mod adds to the HUD after the game, so it is worked out for every frame from now on");
	}

	/** Only for the test. */
	public static void forget() {
		found = null;
	}

	/** The classes of other mods that add to the HUD now. */
	public static Set<String> look() {
		Set<String> others = new TreeSet<>();
		try {
			for (Object part : Game.hudParts()) add(others, part.getClass().getName());
			for (Method method : Game.HUD.getDeclaredMethods()) {
				MixinMerged merged = method.getAnnotation(MixinMerged.class);
				if (merged != null) add(others, merged.mixin());
			}
		} catch (LinkageError | RuntimeException e) {
			// Fabric or a mod looks different inside than we know, so there could be something.
			others.add(e.toString());
		}
		return others;
	}

	private static void add(Set<String> others, String name) {
		for (String start : HARMLESS) {
			if (name.startsWith(start)) return;
		}
		others.add(name);
	}
}
