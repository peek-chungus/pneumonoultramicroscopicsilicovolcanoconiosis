package dev.pneumono.client.mods;

import dev.pneumono.core.Module.Category;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Mods by others that come with our packs and that the owner picked. All are off at first. Which of them a version of the game has is in pack/mods.json. */
public final class PackMods {
	public static final CrystalOptimizer CRYSTALS = new CrystalOptimizer();
	/** {@code HeroAnchorMixin} asks it. */
	public static final OtherMod ANCHORS = new OtherMod("anchor_optimizer", "Anchor optimizer", "Takes a respawn anchor away the moment you blow it up, so you can place the next block "
			+ "without waiting for the server. Made by the mod Hero's Anchor Optimizer", Category.GAMEPLAY, "herosanchoroptimizer");
	public static final OtherMod FOOD = new WalksyMod("consumable_optimizer", "Consumable optimizer", "Food and golden apples are eaten on time, even with a high ping. "
			+ "Servers can see that you have it. Made by the mod Consumable Optimizer", Category.GAMEPLAY, "consumableoptimizer", "walksy.consumableoptimizer.config.ConsumableOptimizerConfig");
	public static final OtherMod SHIELDS = new WalksyMod("shield_status", "Shield status", "Shields are green while they can block and red while they are broken, yours and those of others. "
			+ "Servers can see that you have it. Made by the mod Shield Statuses", Category.VISUAL, "shieldstatus", "walksy.shieldstatus.config.ShieldStatusConfig");
	public static final OtherMod SHIELD_FIXES = new OwnSwitchMod("shield_fixes", "Shield fixes", "You hear when a shield is hit or breaks, and see when other players really block. "
			+ "Made by the mod Shield Fixes", Category.VISUAL, "shieldfixes", "walksy.shieldfixes.config.ShieldFixesConfig", "modEnabled", null);
	public static final Hitboxes HITBOXES = new Hitboxes();
	public static final Totems TOTEMS = new Totems();
	/** {@code StatusTimerMixin} asks it. It has the id of our own potion timer, which it replaced, so whoever had that on has this on. */
	public static final OtherMod EFFECTS = new OtherMod("effects", "Potion timer", "Writes on the game's own potion icons how long they last. "
			+ "Made by the mod Status Effect Timer", Category.HUD, "statuseffecttimer");
	public static final Shulkers SHULKERS = new Shulkers();
	public static final SkinLayers SKINS = new SkinLayers();

	public static final List<OtherMod> ALL = List.of(CRYSTALS, ANCHORS, FOOD, SHIELD_FIXES, SHIELDS, HITBOXES, TOTEMS, EFFECTS, SHULKERS, SKINS);

	private PackMods() {}

	public static void tick(Minecraft mc) {
		for (OtherMod mod : ALL) mod.tick(mc);
	}
}
