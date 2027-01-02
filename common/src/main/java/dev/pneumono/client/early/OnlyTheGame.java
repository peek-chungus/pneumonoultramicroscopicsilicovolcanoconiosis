package dev.pneumono.client.early;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.LandClasses;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.lang.reflect.Method;
import java.util.List;

/** What other mods add to the land may count on the game doing its steps one after the other, and exactly as always. */
public final class OnlyTheGame {
	/** These change some of the classes that make land, but not the land. */
	private static final List<String> HARMLESS = List.of("dev.pneumono.client.", "net.fabricmc.fabric.", "net.caffeinemc.mods.lithium.", "net.vulkanmod.");

	/** No mod has a kind of land, plant or building of its own, none makes several chunks at a time in a way of its own, and none changes how the game makes them. */
	public static final boolean MAKES_LAND = List.of("c2me", "moonrise").stream().noneMatch(FabricLoader.getInstance()::isModLoaded)
			&& BuiltInRegistries.REGISTRY.entrySet().stream().filter(entry -> entry.getKey().identifier().getPath().startsWith("worldgen/"))
			.allMatch(entry -> entry.getValue().keySet().stream().allMatch(key -> key.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)))
			&& LandClasses.ALL.stream().allMatch(OnlyTheGame::unchanged);

	private OnlyTheGame() {}

	/** Whether no other mod has put code into this class, or into one inside of it. Mixins sign everything that they add. */
	public static boolean unchanged(Class<?> part) {
		for (Class<?> one : part.getNestMembers()) {
			for (Method method : one.getDeclaredMethods()) {
				MixinMerged from = method.getAnnotation(MixinMerged.class);
				if (from == null || HARMLESS.stream().anyMatch(from.mixin()::startsWith) || method.isAnnotationPresent(Accessor.class) || method.isAnnotationPresent(Invoker.class)) continue;
				PneumonoClient.LOGGER.info("{} changes {}, so making land is left to the game", from.mixin(), one.getName());
				return false;
			}
		}
		return true;
	}
}
