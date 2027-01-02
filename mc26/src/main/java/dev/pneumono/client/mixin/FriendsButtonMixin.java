package dev.pneumono.client.mixin;

import dev.pneumono.client.gui.ButtonLook;
import net.minecraft.client.gui.components.FriendsButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The number of people who want to be friends is also shown in the client's own look. */
@Mixin(FriendsButton.class)
abstract class FriendsButtonMixin implements ButtonLook.News {
	@Shadow private int incomingRequestCount;

	@Override
	public int pneumono$news() {
		return incomingRequestCount;
	}
}
