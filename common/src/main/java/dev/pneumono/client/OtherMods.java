package dev.pneumono.client;

import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;

/**
 * Finds out whether another mod adds something to a class of the game. Where we do a piece of the game's work in our own way, that would be
 * missing, so next to mods that nobody has tried with it the game does it itself.
 */
public final class OtherMods {
	/** What these add to such classes was read and tried. */
	private static final Set<String> TRIED = Set.of("dev.pneumono.", "net.fabricmc.", "net.caffeinemc.", "net.vulkanmod.", "net.irisshaders.", "net.beryl.",
			"net.raphimc.immediatelyfast.", "dev.tr7zw.entityculling.", "ca.fxco.moreculling.", "me.flashyreese.mods.sodiumextra.", "snownee.jade.",
			// Which crystals can be hit, and how many totems a player used up behind the name that a server writes with a text display.
			"com.deathmotion.marlowcrystal.", "net.uku3lig.totemcounter.");
	private static final ClassValue<Boolean> CHANGED = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> part) {
			Set<String> others = look(part, TRIED);
			if (!others.isEmpty()) PneumonoClient.LOGGER.info("Another mod changes {}, so the game does its work itself: {}", part.getName(), others);
			return !others.isEmpty();
		}
	};

	private OtherMods() {}

	/** Looks only once for each class, so this can be asked in every frame. */
	public static boolean change(Class<?> part) {
		return CHANGED.get(part);
	}

	/** The classes of mods that add to this one, without those whose names start with one of {@code tried}. */
	public static Set<String> look(Class<?> part, Set<String> tried) {
		Set<String> others = new TreeSet<>();
		try {
			for (Method method : part.getDeclaredMethods()) {
				MixinMerged from = method.getAnnotation(MixinMerged.class);
				if (from != null && tried.stream().noneMatch(from.mixin()::startsWith)) others.add(from.mixin());
			}
		} catch (LinkageError | RuntimeException e) {
			// A mod names something there that doesn't exist, so it did add something.
			others.add(e.toString());
		}
		return others;
	}
}
