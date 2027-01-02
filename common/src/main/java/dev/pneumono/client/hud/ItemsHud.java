package dev.pneumono.client.hud;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.HudPosition.Anchor;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** How many of the items that run out in a fight are left in the player's own inventory. */
public final class ItemsHud extends HudItem {
	private static final long REFRESH = 100_000_000L;
	/** Room for an icon, or for a number and a space before it. */
	private static final int STEP = 20;
	private static final int SPACE = 4;

	/** The sample is for the editor, where the player may have none. */
	private record Kind(Setting.Bool shown, Predicate<ItemStack> is, Supplier<Item> sample, int sampleCount) {}

	private record Count(ItemStack icon, String label, int labelWidth) {
		Count(ItemStack icon, String label) {
			this(icon, label, Minecraft.getInstance().font.width(label));
		}

		int step() {
			return Math.max(STEP, labelWidth + SPACE);
		}
	}

	private final List<Kind> kinds = List.of(
			kind("totems", "Totems", stack -> stack.is(Items.TOTEM_OF_UNDYING), () -> Items.TOTEM_OF_UNDYING, 2),
			kind("golden_apples", "Golden apples", stack -> stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE), () -> Items.GOLDEN_APPLE, 8),
			kind("pearls", "Ender pearls", stack -> stack.is(Items.ENDER_PEARL), () -> Items.ENDER_PEARL, 16),
			kind("arrows", "Arrows", stack -> stack.is(ItemTags.ARROWS), () -> Items.ARROW, 64));
	private List<Count> counts = List.of();
	/** True when the editor has nothing to show but the box's name. */
	private boolean nameOnly;
	private long next;

	public ItemsHud() {
		super("items", "Item counter", "How many totems, golden apples, ender pearls and arrows you have left", false, Anchor.CENTER, Anchor.END, -210, -4);
	}

	private Kind kind(String id, String name, Predicate<ItemStack> is, Supplier<Item> sample, int sampleCount) {
		return new Kind(add(new Setting.Bool(id, name, true)), is, sample, sampleCount);
	}

	@Override
	public void prepare(boolean editing) {
		long now = System.nanoTime();
		if (!editing && next != 0 && now - next < 0) return;
		// The game must not go on with a sample from the editor.
		next = editing ? 0 : now + REFRESH;
		Minecraft mc = Minecraft.getInstance();
		counts = mc.player == null ? List.of() : count(mc.player.getInventory());
		nameOnly = editing && counts.isEmpty();
		// Before the first world, the game can't make items yet.
		if (nameOnly && mc.level != null) {
			counts = kinds.stream().filter(k -> k.shown.get()).map(k -> new Count(new ItemStack(k.sample.get()), Integer.toString(k.sampleCount))).toList();
			nameOnly = counts.isEmpty();
		}
	}

	private List<Count> count(Inventory inventory) {
		List<Count> out = new ArrayList<>();
		for (Kind kind : kinds) {
			if (!kind.shown.get()) continue;
			ItemStack icon = null;
			int total = 0;
			for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
				ItemStack stack = inventory.getItem(slot);
				if (stack.isEmpty() || !kind.is.test(stack)) continue;
				if (icon == null) icon = stack;
				total += stack.getCount();
			}
			if (icon != null) out.add(new Count(icon, Integer.toString(total)));
		}
		return out;
	}

	@Override public int width() {
		if (nameOnly) return 70;
		int width = 0;
		for (Count count : counts) width += count.step();
		return width == 0 ? 0 : width + 2;
	}

	@Override public int fullWidth() {
		int shown = 0;
		for (Kind kind : kinds) if (kind.shown.get()) shown++;
		return Math.max(width(), shown * STEP + 2);
	}

	@Override public int height() {
		return 20;
	}

	@Override
	public void draw(Draw draw) {
		if (nameOnly) draw.text(name, 4, 6, TEXT);
		int right = 0;
		for (Count count : counts) {
			right += count.step();
			draw.item(count.icon, right - 18, 2);
			draw.text(count.label, right - count.labelWidth, 11, TEXT);
		}
	}
}
