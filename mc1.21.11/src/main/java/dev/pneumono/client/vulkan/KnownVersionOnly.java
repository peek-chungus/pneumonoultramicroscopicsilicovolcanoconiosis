package dev.pneumono.client.vulkan;

import com.mojang.logging.LogUtils;
import dev.pneumono.client.start.VulkanClash;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.Config;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The mixins in mixin.vulkan change how VulkanMod works inside, so they are only used with the version they were written for.
 * With any other version, or without VulkanMod, the game runs without them.
 */
public final class KnownVersionOnly implements IMixinConfigPlugin {
	public static final boolean MATCHES = FabricLoader.getInstance().getModContainer("vulkanmod")
			.map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals(VulkanClash.KNOWN)).orElse(false);

	@Override
	public boolean shouldApplyMixin(String target, String mixin) {
		return MATCHES || !mixin.startsWith("dev.pneumono.client.mixin.vulkan.");
	}

	@Override
	public void onLoad(String mixinPackage) {
		if (MATCHES && !Boolean.getBoolean("pneumono.baseline") && FabricLoader.getInstance().isModLoaded("xaerolib")) goLast("xaerolib.mixins.json");
	}

	/**
	 * XaeroLib, a part of Xaero's maps, changes a method that VulkanMod replaces. The change has to come after that, but both came at the
	 * usual time, 1000, so the game did not start. A mod can only ask for its own mixins to come later, so this does it for XaeroLib.
	 */
	private static void goLast(String mixins) {
		try {
			Field all = Config.class.getDeclaredField("allConfigs");
			all.setAccessible(true);
			IMixinConfig config = ((Config) ((Map<?, ?>) all.get(null)).get(mixins)).getConfig();
			Field priority = config.getClass().getDeclaredField("mixinPriority");
			priority.setAccessible(true);
			if (priority.getInt(config) <= 1000) priority.setInt(config, 1100);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LogUtils.getLogger().warn("Xaero's maps may stop the game at the start, because their changes could not be moved behind those of VulkanMod", e);
		}
	}

	@Override public String getRefMapperConfig() {
		return null;
	}

	@Override public void acceptTargets(Set<String> mine, Set<String> others) {}

	@Override public List<String> getMixins() {
		return null;
	}

	@Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

	@Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
