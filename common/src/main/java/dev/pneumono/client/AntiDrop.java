package dev.pneumono.client;

import dev.pneumono.client.gui.AntiDropScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/**
 * Items that the player picked are not dropped by accident, only while a key is held. This is the AntiDrop mod of the client's owner. A
 * drop that is stopped never starts, so the server gets nothing. The picked items stay in the file of that mod, which has one on each line.
 */
public final class AntiDrop extends Module {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("antidrop.txt");
	private final Set<String> locked = new TreeSet<>();
	private boolean opens;

	AntiDrop() {
		super("anti_drop", "Anti-drop", "Items that you pick can't be dropped by accident", Category.GAMEPLAY, false);
	}

	void load() {
		try {
			if (Files.exists(FILE)) Files.readAllLines(FILE).stream().map(String::strip).filter(id -> !id.isEmpty()).forEach(locked::add);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not read {}", FILE, e);
		}
		Game.registerCommand("antidrop", () -> opens = true);
	}

	/** The chat closes after a command, and would take a screen that opens at once with it. */
	void tick(Minecraft mc) {
		if (!opens) return;
		opens = false;
		if (mc.player != null) Game.setScreen(new AntiDropScreen(null));
	}

	public static String id(Item item) {
		return BuiltInRegistries.ITEM.getKey(item).toString();
	}

	public boolean locked(String id) {
		return locked.contains(id);
	}

	/** Returns whether it could be saved. */
	public boolean toggle(String id) {
		if (!locked.remove(id)) locked.add(id);
		try {
			Files.createDirectories(FILE.getParent());
			Files.write(FILE, locked);
			return true;
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save {}", FILE, e);
			return false;
		}
	}

	/** Whether this item has to stay where it is. */
	public boolean stops(ItemStack stack) {
		if (!on() || stack.isEmpty() || !locked(id(stack.getItem()))) return false;
		KeyMapping key = PneumonoClient.ANTI_DROP_KEY;
		return !Game.held(key) || OwnKeys.takenBy(key) != null;
	}

	/**
	 * The same for a click in an inventory.
	 *
	 * @param slot     what was clicked, or null
	 * @param throwing whether this is the drop key over a slot
	 * @param clicking whether this is a normal click, which drops what the mouse carries if it is outside of the window
	 */
	public boolean stopsClick(Player player, Slot slot, int index, boolean throwing, boolean clicking) {
		if (throwing) return slot != null && stops(slot.getItem());
		return clicking && index == AbstractContainerMenu.SLOT_CLICKED_OUTSIDE && stops(player.containerMenu.getCarried());
	}

	public boolean stopsClick(Player player, int index, boolean throwing, boolean clicking) {
		AbstractContainerMenu menu = player.containerMenu;
		return stopsClick(player, index >= 0 && index < menu.slots.size() ? menu.getSlot(index) : null, index, throwing, clicking);
	}
}
