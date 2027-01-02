package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.MorePauseScreen;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.FriendsButton;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

/**
 * Instead of a row of four icons, the pause menu gets two buttons like the others: one for friends, and one that opens the rest. The
 * row stays as high as it was, so all other buttons are where they are without us.
 */
@Mixin(PauseScreen.class)
abstract class PauseIconsMixin extends Screen {
	@Shadow private @Nullable FriendsButton friends;

	private PauseIconsMixin(Component title) {
		super(title);
	}

	@WrapOperation(method = "createPauseMenu", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/layouts/GridLayout$RowHelper;addChild(Lnet/minecraft/client/gui/layouts/LayoutElement;ILnet/minecraft/client/gui/layouts/LayoutSettings;)Lnet/minecraft/client/gui/layouts/LayoutElement;"))
	private LayoutElement pneumono$twoButtons(GridLayout.RowHelper rows, LayoutElement added, int columns, LayoutSettings settings, Operation<LayoutElement> add) {
		if (!Modules.LOOK.buttons() || !(added instanceof LinearLayout row)) return add.call(rows, added, columns, settings);
		List<AbstractWidget> others = new ArrayList<>();
		row.visitWidgets(others::add);
		// Not the row that we know, so it is better left alone.
		if (!others.remove(friends) || others.isEmpty()) return add.call(rows, added, columns, settings);
		MorePauseScreen.half(friends);
		rows.addChild(friends);
		rows.addChild(MorePauseScreen.button(this, others));
		return added;
	}
}
