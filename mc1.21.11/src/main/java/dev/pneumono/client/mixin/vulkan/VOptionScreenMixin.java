package dev.pneumono.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.vulkan.VideoRow;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.vulkanmod.config.gui.OptionBlock;
import net.vulkanmod.config.gui.VOptionList;
import net.vulkanmod.config.gui.VOptionScreen;
import net.vulkanmod.config.gui.widget.VAbstractWidget;
import net.vulkanmod.config.gui.widget.VTextInputWidget;
import net.vulkanmod.config.option.Option;
import net.vulkanmod.config.option.OptionPage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** VulkanMod's video settings lost changes without a word, and did not always show what is really set. */
@Mixin(VOptionScreen.class)
abstract class VOptionScreenMixin extends Screen {
	@Shadow @Final private List<OptionPage> optionPages;
	@Shadow private OptionPage searchResultsPage;
	@Shadow private int currentListIdx;
	@Shadow private boolean isSearchActive;
	@Shadow private VTextInputWidget searchField;

	private VOptionScreenMixin(Component title) {
		super(title);
	}

	@Shadow
	private void applyOptions() {
		throw new AssertionError();
	}

	@Shadow
	private void performSearch(String text) {
		throw new AssertionError();
	}

	@Shadow
	private void updateState() {
		throw new AssertionError();
	}

	@Unique
	private List<Option<?>> pneumono$rows() {
		List<Option<?>> rows = new ArrayList<>();
		for (OptionPage page : optionPages) for (OptionBlock block : page.optionBlocks) rows.addAll(List.of(block.options()));
		return rows;
	}

	/**
	 * Every change needed a press of Apply, but Done could be pressed without it, and then nothing had changed. Done now means the
	 * same as in the rest of the game. Undo takes changes back.
	 */
	@Override
	public void removed() {
		if (!PneumonoClient.BASELINE) {
			for (Option<?> row : pneumono$rows()) {
				if (!row.isChanged()) continue;
				applyOptions();
				break;
			}
			minecraft.options.save();
		}
		super.removed();
	}

	/** A graphics preset changes twelve other settings, so it comes first. Otherwise it would undo what the player changed besides it. */
	@Inject(method = "applyOptions", at = @At("HEAD"), require = 0)
	private void pneumono$presetFirst(CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		for (Option<?> row : pneumono$rows()) if (row.isChanged() && row.getNewValue() instanceof GraphicsPreset) row.apply();
	}

	/** The rows of those twelve went on showing the old values. */
	@Inject(method = "applyOptions", at = @At("RETURN"), require = 0)
	private void pneumono$showWhatIsSet(CallbackInfo info) {
		if (PneumonoClient.BASELINE) return;
		for (Option<?> row : pneumono$rows()) ((VideoRow) row).pneumono$read();
		updateState();
	}

	/** When the window gets another size, all rows are made anew. What was changed in the old ones was gone. */
	@SuppressWarnings("unchecked")
	@WrapMethod(method = "init", require = 0)
	private void pneumono$keepChanges(Operation<Void> init) {
		List<Option<?>> before = pneumono$rows();
		String text = searchField == null ? "" : searchField.getInput();
		init.call();
		List<Option<?>> now = pneumono$rows();
		if (before.size() != now.size() || PneumonoClient.BASELINE) return;
		for (int i = 0; i < now.size(); i++) {
			if (before.get(i).isChanged()) ((Option<Object>) now.get(i)).setNewValue(before.get(i).getNewValue());
		}
		if (isSearchActive) {
			searchField.setInput(text);
			performSearch(text);
		}
		updateState();
	}

	/** Every new page came with buttons to apply and undo changes, also when there were none. */
	@Inject(method = "buildPage", at = @At("RETURN"), require = 0)
	private void pneumono$rightButtons(CallbackInfo info) {
		if (!PneumonoClient.BASELINE) updateState();
	}

	/** A slider that was let go of outside of the list stayed held: no other row showed its help until the next click. */
	@Inject(method = "mouseReleased", at = @At("HEAD"), require = 0)
	private void pneumono$letGo(MouseButtonEvent click, CallbackInfoReturnable<Boolean> info) {
		if (click.button() != 0 || PneumonoClient.BASELINE) return;
		VOptionList list = (isSearchActive ? searchResultsPage : optionPages.get(currentListIdx)).getOptionList();
		// Far away from all rows, only a held one counts as the one below the mouse
		VAbstractWidget held = list.getHoveredWidget(-1, -1);
		if (held == null) return;
		held.setFocused(false);
		if (!held.isMouseOver(click.x(), click.y())) list.mouseReleased(new MouseButtonEvent(held.getX(), held.getY() + held.getHeight() / 2.0, click.buttonInfo()));
	}
}
