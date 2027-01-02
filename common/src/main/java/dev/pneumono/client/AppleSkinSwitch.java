package dev.pneumono.client;

import squeek.appleskin.api.AppleSkinApi;
import squeek.appleskin.api.event.HUDOverlayEvent;
import squeek.appleskin.api.event.TooltipOverlayEvent;

/**
 * Tells AppleSkin not to show anything while {@link Saturation} is off. AppleSkin asks other mods before each thing it draws, so its own
 * settings stay as the player has them, and the switch works at once. Only AppleSkin loads this class.
 */
public final class AppleSkinSwitch implements AppleSkinApi {
	@Override
	public void registerEvents() {
		HUDOverlayEvent.Saturation.EVENT.register(event -> event.isCanceled |= off());
		HUDOverlayEvent.HungerRestored.EVENT.register(event -> event.isCanceled |= off());
		HUDOverlayEvent.HealthRestored.EVENT.register(event -> event.isCanceled |= off());
		HUDOverlayEvent.Exhaustion.EVENT.register(event -> event.isCanceled |= off());
		TooltipOverlayEvent.Pre.EVENT.register(event -> event.isCanceled |= off());
	}

	/** Baseline mode leaves other mods alone. */
	public static boolean off() {
		return !PneumonoClient.BASELINE && !Modules.SATURATION.on();
	}
}
