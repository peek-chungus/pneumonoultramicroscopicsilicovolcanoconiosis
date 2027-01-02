package dev.pneumono.client.mixin;

import dev.pneumono.client.Displays;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Remembers how far a display reaches, for {@link Displays}. */
@Mixin(Display.class)
abstract class DisplayMixin implements Displays.Measured {
	@Unique private Displays.Reach pneumono$reach;

	@Override
	public Displays.Reach pneumono$reach() {
		return pneumono$reach;
	}

	@Override
	public void pneumono$reach(Displays.Reach reach) {
		pneumono$reach = reach;
	}
}
