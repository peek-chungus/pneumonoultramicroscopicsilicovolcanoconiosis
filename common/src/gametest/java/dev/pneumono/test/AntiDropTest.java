package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.AntiDrop;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.AntiDropScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Drops a sword in every way there is, with anti-drop off, on, and with its key held. */
public final class AntiDropTest implements FabricClientGameTest {
	private static final AntiDrop ANTI_DROP = Modules.ANTI_DROP;
	private static final String SWORD = "minecraft:diamond_sword";

	private enum Way { HAND, SLOT, OUTSIDE }

	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		check(!ANTI_DROP.enabled.defaultValue, "it is on for new players");
		context.getInput().resizeWindow(1920, 1080);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			this.world = world;
			Chunks.waitFor(world);
			picking();
			for (String mode : new String[] {"survival", "creative"}) {
				world.getServer().runCommand("gamemode " + mode + " @a");
				for (Way way : Way.values()) {
					String how = way + " in " + mode;
					ANTI_DROP.enabled.set(false);
					check(!keeps(way, false), "nothing is dropped from " + how + " while it is off, so this tests nothing");
					ANTI_DROP.enabled.set(true);
					check(keeps(way, false), "a locked item was dropped from " + how);
					check(!keeps(way, true), "holding the key does not drop it from " + how);
				}
			}
			ANTI_DROP.toggle(SWORD);
			check(!keeps(Way.HAND, false), "an item that is not locked stays");
			ANTI_DROP.toggle(SWORD);
		} finally {
			context.runOnClient(mc -> {
				if (ANTI_DROP.locked(SWORD)) ANTI_DROP.toggle(SWORD);
				ANTI_DROP.enabled.reset();
			});
			context.getInput().resizeWindow(854, 480);
		}
	}

	/** From the chat and from the menu. The sword is first, because the player has one. */
	private void picking() {
		sword();
		context.setScreen(() -> new ChatScreen("", false));
		context.getInput().typeChars("/antidrop");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitForScreen(AntiDropScreen.class);
		context.waitTicks(20);
		context.takeScreenshot("anti-drop-off");
		ANTI_DROP.enabled.set(true);
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Mods");
		context.waitTicks(10);
		context.takeScreenshot("anti-drop-tile");
		context.clickScreenButton("Anti-drop settings");
		context.waitTicks(10);
		context.takeScreenshot("anti-drop-settings");
		MenuTest.settle(context);
		context.clickScreenButton("Pick items");
		context.waitForScreen(AntiDropScreen.class);
		context.getInput().typeChars("diamond sword");
		context.waitTicks(20);
		// 18 columns of 20, in the middle.
		double[] first = context.computeOnClient(mc -> new double[] {((Game.screen().width - 18 * 20) / 2 + 10) * scale(true), (34 + 10) * scale(true)});
		context.getInput().setCursorPos(first[0], first[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
		context.takeScreenshot("anti-drop-locked");
		check(ANTI_DROP.locked(SWORD), "a click on the diamond sword does not lock it");
		context.setScreen(() -> null);
	}

	private void sword() {
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("kill @e[type=item]");
		world.getServer().runCommand("item replace entity @a hotbar.0 with diamond_sword");
		context.runOnClient(mc -> {
			// In creative mode, what the mouse carried when the inventory closed is still there the next time.
			mc.player.inventoryMenu.setCarried(ItemStack.EMPTY);
			mc.player.getInventory().setSelectedSlot(0);
		});
		context.waitTicks(5);
	}

	/** Whether the player still has the sword after dropping it this way. */
	private boolean keeps(Way way, boolean key) {
		sword();
		if (way != Way.HAND) {
			context.getInput().pressKey(options -> options.keyInventory);
			context.waitTicks(5);
			boolean creative = context.computeOnClient(mc -> mc.player.hasInfiniteMaterials());
			// The first place of the hotbar, in the middle of the window that the game draws.
			toSlot(creative ? 195 : 176, creative ? 136 : 166, creative ? 17 : 16, creative ? 120 : 150);
		}
		if (way == Way.OUTSIDE) {
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(3);
			check(context.computeOnClient(mc -> mc.player.containerMenu.getCarried().is(Items.DIAMOND_SWORD)), "the test did not pick the sword up");
			context.getInput().setCursorPos(20, 20);
			context.waitTick();
		}
		if (key) context.getInput().holdKey(PneumonoClient.ANTI_DROP_KEY);
		if (way == Way.OUTSIDE) context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		else context.getInput().pressKey(options -> options.keyDrop);
		context.waitTicks(5);
		if (key) context.getInput().releaseKey(PneumonoClient.ANTI_DROP_KEY);
		boolean kept = context.computeOnClient(mc -> mc.player.containerMenu.getCarried().is(Items.DIAMOND_SWORD) || mc.player.getInventory().countItem(Items.DIAMOND_SWORD) > 0);
		context.setScreen(() -> null);
		context.waitTicks(3);
		return kept;
	}

	private void toSlot(int width, int height, int x, int y) {
		double[] at = context.computeOnClient(mc -> new double[] {((mc.getWindow().getGuiScaledWidth() - width) / 2 + x) * scale(false), ((mc.getWindow().getGuiScaledHeight() - height) / 2 + y) * scale(false)});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
	}

	private static double scale(boolean ours) {
		return Minecraft.getInstance().getWindow().getGuiScale() * (ours ? (double) Game.uiScale() : 1);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
