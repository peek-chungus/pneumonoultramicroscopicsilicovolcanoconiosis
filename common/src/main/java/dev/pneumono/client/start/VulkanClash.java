package dev.pneumono.client.start;

import dev.pneumono.core.Digits;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.fabricmc.loader.impl.FormattedException;
import net.fabricmc.loader.impl.gui.FabricGuiEntry;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Some mods can't run next to VulkanMod, mostly because they draw with OpenGL themselves. The game crashed at the start or when a world
 * opened, with a report that few players understand or with none at all. This says what to do instead, before anything of the game is loaded.
 */
public final class VulkanClash implements PreLaunchEntrypoint {
	/** The version of VulkanMod that everything in {@code mixin.vulkan} was written for. */
	public static final String KNOWN = "0.6.8+1.21.11";
	/** Each one was tried next to VulkanMod 0.6.8 and crashed the game, and each one works in the pack with Sodium. */
	private static final List<Clash> CLASHING = List.of(new Clash("xaerominimap", "Xaero's Minimap"), new Clash("xaeroworldmap", "Xaero's World Map"),
			new Clash("physicsmod", "Physics Mod"), new Clash("cwb", "Cubes Without Borders"), new Clash("flashback", "Flashback"),
			new Clash("distanthorizons", "Distant Horizons"), new Clash("essential-container", "Essential"));
	/**
	 * Xaero's maps do run, but only because {@code mixin.vulkan.Xaero*} changes these methods of theirs. Each line has a class first. All
	 * versions of the maps for 1.21.11 have them, except the first one of December 2025.
	 */
	private static final Map<String, List<String>> CHANGED = Map.of(
			"xaerolib", List.of("xaero/lib/client/graphics/DynamicImmediateGpuBuffer allocateSlice"),
			"xaerominimap", List.of("xaero/common/graphics/OpenGlHelper generateMipmaps",
					"xaero/common/graphics/renderer/multitexture/MultiTextureRenderTypeRendererProvider defaultTextureBind"),
			"xaeroworldmap", List.of("xaero/map/MapLimiter updateAvailableVRAM", "xaero/map/region/texture/RegionTexture writeToUnpackPBO uploadBufferHelper",
					"xaero/map/graphics/renderer/multitexture/MultiTextureRenderTypeRendererProvider defaultTextureBind",
					"xaero/map/graphics/OpenGlHelper copyBGRAUnpackBufferToMapTexture copyBGRAUnpackBufferToSubMapTexture uploadBGRABufferToMapTexture "
							+ "copyTextureToBGRAPackBuffer downloadMapTextureToBGRABuffer deleteTextures deleteBuffers generateMipmaps"));

	private record Clash(String id, String name) {
		boolean isMap() {
			return CHANGED.containsKey(id);
		}
	}

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("vulkanmod")) return;
		Digits.useLatin();
		// For trying out a newer version of one of them.
		if (Boolean.getBoolean("pneumono.allowClashes")) return;
		List<String> names = CLASHING.stream().filter(mod -> loader.isModLoaded(mod.id) && !runs(mod)).map(mod -> mod.isMap() ? mod.name + " " + version(mod.id) : mod.name).toList();
		if (names.isEmpty()) return;
		boolean one = names.size() == 1;
		String title = one ? names.getFirst() + " can't run with VulkanMod" : "Some mods can't run with VulkanMod";
		String help = "Take " + (one ? "it" : "these") + " out of the mods folder and start again: " + String.join(", ", names) + ".\n"
				+ (one ? "It does" : "They do") + " not work with VulkanMod, which draws the game in this pack. The 1.21.11-sodium pack can run " + (one ? "it." : "them.");
		if (names.toString().contains("Xaero")) help += "\nXaero's Minimap 26.6.2, World Map 1.47.2 and VulkanMod 0.6.8 do run together.";
		// Not the client's own logger, because its class would load the game too early.
		LoggerFactory.getLogger("pneumono").error("{}\n{}", title, help);
		try {
			Window.show(title, help);
		} catch (LinkageError e) {
			throw new IllegalStateException(title + ". " + help);
		}
	}

	private static String version(String mod) {
		return FabricLoader.getInstance().getModContainer(mod).map(found -> found.getMetadata().getVersion().getFriendlyString()).orElse("");
	}

	private static boolean runs(Clash mod) {
		// There is an add-on that makes it draw with VulkanMod. Whether it fits the version is up to the player who added it.
		if (mod.id.equals("distanthorizons")) return FabricLoader.getInstance().isModLoaded("dh-vulkanmod");
		return mod.isMap() && version("vulkanmod").equals(KNOWN) && !Boolean.getBoolean("pneumono.baseline") && isAsKnown("xaerolib") && isAsKnown(mod.id);
	}

	/** Whether everything is still there that the client changes in this part of Xaero's maps. */
	private static boolean isAsKnown(String mod) {
		return CHANGED.get(mod).stream().allMatch(line -> {
			List<String> names = List.of(line.split(" "));
			try {
				Path file = FabricLoader.getInstance().getModContainer(mod).orElseThrow().findPath(names.getFirst() + ".class").orElseThrow();
				return ClassFile.methods(Files.readAllBytes(file)).containsAll(names.subList(1, names.size()));
			} catch (IOException | RuntimeException e) {
				return false;
			}
		});
	}

	/** On its own, because this comes from inside the mod loader and may change. Then only this must fail, and not every start. */
	private static final class Window {
		static void show(String title, String help) {
			FabricGuiEntry.displayError(title, new FormattedException(title, help), true);
		}
	}
}
