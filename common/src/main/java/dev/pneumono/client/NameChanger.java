package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.NameAlias;
import dev.pneumono.core.NameAlias.Part;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Shows another name wherever a text on this screen has the player's own: in chat, over the head, in lists, on signs. It changes texts at
 * the moment they are measured and drawn, so what they really say stays the same for everything else, and for the server. Boxes that the
 * player types in show what is really there.
 */
public final class NameChanger extends Module {
	/** A look at the same text happens several times per frame. */
	private static final Map<FormattedText, FormattedText> KNOWN = new IdentityHashMap<>();
	/** Someone could make a new text for every frame. */
	private static final int MOST = 4096;
	/** The player's name and the one to show, or null while nothing is replaced. */
	private static volatile String real;
	private static volatile String shown;
	/** Changes with both, for texts that were kept from before. */
	public static volatile int version;
	/** Above 0 while something draws or measures what the player types. */
	private static int typed;

	public final Setting.Text name = add(new Setting.Text("name", "Name to show", "Player", 32));

	NameChanger() {
		super("name_changer", "Name changer", "Shows another name wherever yours would be, such as in chat and over your head. Only on your screen, others still see your real one", Category.GAMEPLAY, false);
	}

	/** Called in every tick, also in menus. */
	void tick(Minecraft minecraft) {
		KNOWN.clear();
		String own = on() ? minecraft.getUser().getName() : null;
		String next = name.get().isBlank() ? name.defaultValue : name.get().strip();
		// A new name with the old one in it would be replaced again and again.
		if (own == null || own.isBlank() || NameAlias.find(next, own, 0) >= 0) own = next = null;
		if (Objects.equals(own, real) && Objects.equals(next, shown)) return;
		real = own;
		shown = next;
		version++;
		TextOrder.forget();
		Texts.forget();
		TickCache.newTick();
		if (minecraft.level != null) Game.chat().rescaleChat();
	}

	/** The text to show for this one. Most stay as they are. */
	public static FormattedText text(FormattedText text) {
		String name = real, alias = shown;
		if (name == null || alias == null || text == null) return text;
		boolean ours = Minecraft.getInstance().isSameThread();
		if (!ours) return replace(text, name, alias);
		if (typed > 0) return text;
		FormattedText known = KNOWN.get(text);
		if (known != null) return known;
		known = replace(text, name, alias);
		if (KNOWN.size() < MOST) KNOWN.put(text, known);
		return known;
	}

	public static String text(String text) {
		String name = real, alias = shown;
		return name == null || alias == null || text == null || typing() ? text : NameAlias.replace(text, name, alias);
	}

	private static FormattedText replace(FormattedText text, String name, String alias) {
		if (NameAlias.find(Game.plain(text), name, 0) < 0) return text;
		List<Part<Style>> parts = new ArrayList<>();
		Game.visit(text, (style, part) -> {
			parts.add(new Part<>(style, part));
			return Optional.empty();
		});
		return FormattedText.composite(NameAlias.replace(parts, name, alias).stream().map(part -> FormattedText.of(part.text(), part.style())).toList());
	}

	/** Whether what is drawn now is what the player types. */
	public static boolean typing() {
		return typed > 0 && Minecraft.getInstance().isSameThread();
	}

	/** Between these two calls, on the render thread, texts are shown as they are. */
	public static void startTyped() {
		typed++;
	}

	public static void endTyped() {
		typed--;
	}
}
