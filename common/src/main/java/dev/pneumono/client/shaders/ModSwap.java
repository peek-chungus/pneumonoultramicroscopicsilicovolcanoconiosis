package dev.pneumono.client.shaders;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pneumono.core.OnDemandMod;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Looks ahead to a start with other mods. If a mod that the player added needs one that goes away, or one of them refuses the other,
 * Fabric Loader stops that start before the client can take anything back, and every start after it.
 */
final class ModSwap {
	private ModSwap() {}

	/**
	 * A player can add a mod that needs Sodium while shaders are on. Then the next start keeps the mods that came with shaders, also if
	 * those are off by then. Returns the name of such a mod, or null if the start without shaders works.
	 */
	static String loadWithoutShaders(OnDemandMod nextStart) throws IOException {
		FabricLoader loader = FabricLoader.getInstance();
		boolean back = (loader.isModLoaded("iris") || loader.isModLoaded("beryl")) && !nextStart.jarsOtherwise().isEmpty();
		String clash = back ? clash(nextStart.jarsOtherwise(), nextStart.jars()) : null;
		nextStart.loadNext(clash != null);
		return clash;
	}

	/** The name of a loaded mod that would stop the next start, or null. */
	static String clash(List<Path> comingJars, List<Path> leavingJars) {
		Map<String, Version> coming = new HashMap<>(), leaving = new HashMap<>();
		Map<String, List<VersionPredicate>> refused = new HashMap<>();
		read(comingJars, coming, refused);
		read(leavingJars, leaving, new HashMap<>());
		leaving.keySet().removeAll(coming.keySet());
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			ModMetadata about = mod.getMetadata();
			if (leaves(mod, leaving)) continue;
			// Of two copies of a mod Fabric Loader takes the newer one, so a loaded copy says nothing about the coming one.
			boolean stops = !coming.containsKey(about.getId()) && (refuses(refused, about.getId(), about.getVersion())
					|| about.getProvides().stream().anyMatch(id -> refuses(refused, id, about.getVersion())));
			for (ModDependency rule : about.getDependencies()) {
				String other = rule.getModId();
				stops |= switch (rule.getKind()) {
					case DEPENDS -> leaving.containsKey(other);
					case BREAKS -> coming.containsKey(other) && rule.matches(coming.get(other));
					default -> false;
				};
			}
			if (stops) return about.getName();
		}
		return null;
	}

	private static boolean refuses(Map<String, List<VersionPredicate>> refused, String id, Version version) {
		return refused.getOrDefault(id, List.of()).stream().anyMatch(range -> range.test(version));
	}

	/** Mods can bring others inside their jar, which go with them. */
	private static boolean leaves(ModContainer mod, Map<String, Version> leaving) {
		return leaving.containsKey(mod.getMetadata().getId()) || mod.getContainingMod().map(outer -> leaves(outer, leaving)).orElse(false);
	}

	/**
	 * What the jars are and which versions of other mods they refuse, without loading them. What they need is not looked at, because the
	 * pack brings that. A jar that can't be read is left out, since Fabric Loader has the last word anyway.
	 */
	private static void read(List<Path> jars, Map<String, Version> mods, Map<String, List<VersionPredicate>> refused) {
		for (Path jar : jars) {
			try (ZipFile zip = new ZipFile(jar.toFile())) {
				ZipEntry entry = zip.getEntry("fabric.mod.json");
				if (entry == null) continue;
				try (Reader in = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
					JsonObject about = JsonParser.parseReader(in).getAsJsonObject();
					Version version = Version.parse(about.get("version").getAsString());
					mods.put(about.get("id").getAsString(), version);
					if (about.has("provides")) for (JsonElement also : about.getAsJsonArray("provides")) mods.put(also.getAsString(), version);
					if (about.has("breaks")) for (Map.Entry<String, JsonElement> rule : about.getAsJsonObject("breaks").entrySet()) {
						// One range, or a list of them
						List<JsonElement> ranges = rule.getValue().isJsonArray() ? rule.getValue().getAsJsonArray().asList() : List.of(rule.getValue());
						for (JsonElement range : ranges) refused.computeIfAbsent(rule.getKey(), id -> new ArrayList<>()).add(VersionPredicate.parse(range.getAsString()));
					}
				}
			} catch (IOException | RuntimeException | VersionParsingException e) {
				// See above
			}
		}
	}
}
