package dev.pneumono.client.slop;

import dev.pneumono.core.Module;

/** Only keeps its place in the menu until there is something behind it. */
public final class EmoteWheel extends Module {
	public static final String SOON = "Work in progress. There is nothing here yet";

	public EmoteWheel() {
		super("emote_wheel", "Emote wheel", SOON, Category.GAMEPLAY, false);
	}
}
