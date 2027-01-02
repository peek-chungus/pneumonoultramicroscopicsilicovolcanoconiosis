package dev.pneumono.client.vulkan;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.Resource;
import org.apache.commons.io.IOUtils;
import org.lwjgl.util.shaderc.Shaderc;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Many resource packs bring shaders of their own. VulkanMod takes each one apart to translate it, and gives up on a lot that every
 * graphics driver knows. This writes them in the way that it understands.
 */
public final class PackShaders {
	private static final Identifier ITEMS = Identifier.withDefaultNamespace("core/rendertype_item_entity_translucent_cull");
	private static final Pattern NUMBER = Pattern.compile("\\blayout\\s*\\(\\s*location\\s*=\\s*\\d+\\s*\\)\\s*(?=(?:flat|smooth|noperspective|in|out)\\b)");
	private static final Pattern ORDER = Pattern.compile("\\b(in|out)\\s+(flat|smooth|noperspective)\\b");
	private static final Pattern OUTPUT = Pattern.compile("\\bout\\s+\\w+\\s+(\\w+)\\s*;");
	private static final Pattern INPUT = Pattern.compile("(?:\\b(?:flat|smooth|noperspective)\\s+)?\\bin\\s+(\\w+)\\s+(\\w+)\\s*;");
	private static final Pattern DRAW = Pattern.compile("\\bgl_(BaseVertex|BaseInstance|DrawID)\\b");
	private static final Pattern PARAMETER = Pattern.compile("([(,])\\s*(const\\s+)?in\\s+(?=\\w)");
	private static final Pattern BLOCK = Pattern.compile("(\\buniform\\s+\\w+\\s*\\{)([^}]*)}");
	private static final Pattern WHOLE_FLOAT = Pattern.compile("(?<![\\w.])(\\d+)[fF]\\b");

	private PackShaders() {}

	/** The shader without the resource packs of the player or a server, or null if there is none. */
	public static String own(Identifier shader, ShaderType type) {
		return read(type.idConverter().idToFile(shader), false);
	}

	/** The file with everything that it imports, or null if there is none. */
	static String read(Identifier file, boolean packs) {
		String source = readAlone(file, packs);
		if (source == null) return null;
		Set<String> imported = new HashSet<>();
		return String.join("", new GlslPreprocessor() {
			@Override
			public String applyImport(boolean relative, String name) {
				return imported.add(name) ? readAlone(Identifier.parse(name).withPrefix("shaders/include/"), packs) : null;
			}
		}.process(source));
	}

	private static String readAlone(Identifier file, boolean packs) {
		for (Resource resource : Minecraft.getInstance().getResourceManager().getResourceStack(file).reversed()) {
			PackSource from = resource.source().location().source();
			if (!packs && (from == PackSource.DEFAULT || from == PackSource.SERVER || from == PackSource.WORLD)) continue;
			try (Reader in = resource.openAsReader()) {
				return IOUtils.toString(in);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
		return null;
	}

	/**
	 * VulkanMod draws items with a shader of its own and never looks at the one in a pack, so packs with glowing or moving items did
	 * not work. The two only differ in that VulkanMod hands over one part in whole numbers. Null if no pack changes this shader.
	 */
	public static String items(Identifier shader, ShaderType type, ShaderSource packs) {
		if (type != ShaderType.VERTEX || !shader.equals(ITEMS)) return null;
		String changed = packs.get(shader, type);
		return changed == null || changed.equals(own(shader, type)) ? null : changed.replaceAll("\\bin\\s+vec2\\s+UV1\\b", "in ivec2 UV1");
	}

	/**
	 * The same shader without all that VulkanMod trips over: comments, conditions, its own numbers for what one shader hands to the
	 * next, the word uniform inside a block that says it already, and parts that the first shader never hands over, which are zero then.
	 *
	 * @param handedOver what the vertex shader hands over. It has to come first, and fills this.
	 */
	public static String simpler(String source, ShaderType type, ShaderDefines defines, Set<String> handedOver) {
		String text = withoutConditions(WHOLE_FLOAT.matcher(source).replaceAll("$1.0"), type, defines);
		text = PARAMETER.matcher(text).replaceAll(found -> found.group(1) + (found.group(2) == null ? "" : "const "));
		text = NUMBER.matcher(text).replaceAll("");
		text = ORDER.matcher(text).replaceAll("$2 $1");
		text = BLOCK.matcher(text).replaceAll(found -> Matcher.quoteReplacement(found.group(1) + found.group(2).replaceAll("\\buniform\\s+", "") + "}"));
		if (type == ShaderType.VERTEX) {
			OUTPUT.matcher(text).results().forEach(found -> handedOver.add(found.group(1)));
			if (DRAW.matcher(text).find()) text = DRAW.matcher(text).replaceAll("$0ARB").replaceFirst("\n", "\n#extension GL_ARB_shader_draw_parameters : enable\n");
		} else {
			text = INPUT.matcher(text).replaceAll(found -> handedOver.contains(found.group(2)) ? found.group() : found.group(1) + " " + found.group(2) + " = " + found.group(1) + "(0);");
		}
		return text;
	}

	private static String withoutConditions(String source, ShaderType type, ShaderDefines defines) {
		long compiler = Shaderc.shaderc_compiler_initialize(), options = Shaderc.shaderc_compile_options_initialize(), result = 0;
		try {
			Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_opengl, 0);
			Shaderc.shaderc_compile_options_set_forced_version_profile(options, 450, Shaderc.shaderc_profile_core);
			for (String flag : defines.flags()) Shaderc.shaderc_compile_options_add_macro_definition(options, flag, null);
			defines.values().forEach((name, value) -> Shaderc.shaderc_compile_options_add_macro_definition(options, name, value));
			result = Shaderc.shaderc_compile_into_preprocessed_text(compiler, source, type == ShaderType.VERTEX ? Shaderc.shaderc_vertex_shader : Shaderc.shaderc_fragment_shader, "shader", "main", options);
			if (Shaderc.shaderc_result_get_compilation_status(result) != Shaderc.shaderc_compilation_status_success) throw new IllegalArgumentException(Shaderc.shaderc_result_get_error_message(result));
			String text = StandardCharsets.UTF_8.decode(Shaderc.shaderc_result_get_bytes(result)).toString().strip();
			return text.startsWith("#version") ? text : "#version 330\n" + text;
		} finally {
			if (result != 0) Shaderc.shaderc_result_release(result);
			Shaderc.shaderc_compile_options_release(options);
			Shaderc.shaderc_compiler_release(compiler);
		}
	}
}
