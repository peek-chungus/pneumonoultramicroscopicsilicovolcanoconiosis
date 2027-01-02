package dev.pneumono.client.gui;

import dev.pneumono.core.Module;

import java.util.Map;

/** The short label that each feature has in the menu, and other words for it. Its picture has the feature's id in icons.txt. A feature without one gets its name and first letter. */
final class Icons {
	private static final Map<String, String> LABELS = Map.ofEntries(
			Map.entry("fast_world_load", "Fast loading"),
			Map.entry("quick_start", "Quick start"),
			Map.entry("crowds", "Servers"),
			Map.entry("fast_drawing", "Fast draw"),
			Map.entry("fast_worlds", "Own worlds"),
			Map.entry("smooth_motion", "Smoother"),
			Map.entry("low_latency", "Less delay"),
			Map.entry("fewer_freezes", "Fewer freezes"),
			Map.entry("background_fps", "Idle limit"),
			Map.entry("particles", "Cut particles"),
			Map.entry("zoom", "Zoom"),
			Map.entry("fullbright", "Fullbright"),
			Map.entry("clear_view", "Clear view"),
			Map.entry("block_outline", "Block outline"),
			Map.entry("shaders", "Shaders"),
			Map.entry("title_screen", "Title screen"),
			Map.entry("motion_blur", "Motion blur"),
			Map.entry("fog", "Fog editor"),
			Map.entry("no_fog", "No fog"),
			Map.entry("capes", "Capes"),
			Map.entry("skins", "Skin changer"),
			Map.entry("sprint_toggle", "Toggle sprint"),
			Map.entry("freelook", "Freelook"),
			Map.entry("freecam", "Freecam"),
			Map.entry("crosshair", "Crosshair"),
			Map.entry("screenshots", "Screenshots"),
			Map.entry("keep_playing", "Keep playing"),
			Map.entry("auto_clicker", "Auto clicker"),
			Map.entry("kill_effects", "Kill effects"),
			Map.entry("wings", "Wings"),
			Map.entry("pet", "Pet"),
			Map.entry("media_player", "Media player"),
			Map.entry("custom_text", "Custom text"),
			Map.entry("emote_wheel", "Emote wheel"),
			Map.entry("menu_blur", "Menu blur"),
			Map.entry("anti_drop", "Anti-drop"),
			Map.entry("name_changer", "Name changer"),
			Map.entry("sidebar_and_chat", "Sidebar, chat"),
			Map.entry("items", "Item counter"),
			Map.entry("saturation", "Saturation"),
			Map.entry("fps", "FPS"),
			Map.entry("cps", "CPS"),
			Map.entry("coordinates", "Coords"),
			Map.entry("ping", "Ping"),
			Map.entry("tps", "TPS"),
			Map.entry("clock", "Clock"),
			Map.entry("effects", "Potion timer"),
			Map.entry("keystrokes", "Keystrokes"),
			Map.entry("armor", "Armor"),
			Map.entry("crystal_optimizer", "Crystals"),
			Map.entry("anchor_optimizer", "Anchors"),
			Map.entry("consumable_optimizer", "Fast eating"),
			Map.entry("shield_fixes", "Shield fixes"),
			Map.entry("shield_status", "Shield status"),
			Map.entry("totem_counter", "Totem counter"),
			Map.entry("shulker_tooltip", "Shulkers"),
			Map.entry("hitboxes", "Hitboxes"),
			Map.entry("skin_layers", "3D skins"));

	/** Other words players use for a feature, for the search. */
	private static final Map<String, String> WORDS = Map.ofEntries(
			Map.entry("crowds", "crowd lobby hypixel multiplayer fps lag"),
			Map.entry("motion_blur", "smooth camera shader"),
			Map.entry("fog", "mist haze render distance"),
			Map.entry("no_fog", "mist haze remove clear nether render distance"),
			Map.entry("capes", "slop cloak cosmetics skin animated moving"),
			Map.entry("skins", "skin character player wardrobe steve alex essential title screen"),
			Map.entry("shaders", "iris beryl pack graphics light sun shadow water"),
			Map.entry("fast_world_load", "world load speed"),
			Map.entry("quick_start", "startup launch boot loading screen"),
			Map.entry("smooth_motion", "smooth stutter lag"),
			Map.entry("low_latency", "low latency input lag response"),
			Map.entry("fewer_freezes", "stutter lag spike hitch smooth"),
			Map.entry("background_fps", "alt tab minimized afk max framerate"),
			Map.entry("particles", "more fps boost lag effects"),
			Map.entry("zoom", "optifine spyglass"),
			Map.entry("fullbright", "night vision brightness gamma dark light"),
			Map.entry("clear_view", "low fire lowfire burning flames no explosion particles smaller small totem pop animation shield sword swords explosion sounds mute texture pack"),
			Map.entry("block_outline", "overlay highlight selection colour xray x-ray hidden edges"),
			Map.entry("title_screen", "theme color colour main menu background"),
			Map.entry("sprint_toggle", "auto sprint toggle run running sneak crouch hold"),
			Map.entry("freelook", "free look alt look around perspective 360 camera f5 third person"),
			Map.entry("freecam", "free cam camera fly spectator drone detach"),
			Map.entry("crosshair", "aim cursor reticle dot"),
			Map.entry("name_changer", "namechanger nick nickname hide name alias streamer username"),
			Map.entry("sidebar_and_chat", "scoreboard score history messages"),
			Map.entry("screenshots", "screenshot picture photo camera gallery viewer f2 copy folder"),
			Map.entry("keep_playing", "loading screen resource texture pack reload transparent background pause"),
			Map.entry("anti_drop", "antidrop lock items throw keep sword"),
			Map.entry("kill_effects", "slop killstreak streak ace valorant sound banner emblem kill effect finisher pvp"),
			Map.entry("wings", "slop cosmetics wing angel dragon butterfly crystal back"),
			Map.entry("pet", "slop cosmetics pets red panda plush animal shoulder"),
			Map.entry("media_player", "slop music spotify song youtube play pause skip next now playing"),
			Map.entry("custom_text", "slop own text write words label message display"),
			Map.entry("emote_wheel", "slop emotes dance soon"),
			Map.entry("menu_blur", "blurred background glass gaussian theme"),
			Map.entry("auto_clicker", "autoclicker click macro afk farm attack use"),
			Map.entry("items", "items totem golden apple pearl arrow count inventory"),
			Map.entry("saturation", "food hunger eat appleskin"),
			Map.entry("fps", "frames performance counter framerate"),
			Map.entry("cps", "clicks per second mouse"),
			Map.entry("coordinates", "coords xyz position direction"),
			Map.entry("ping", "ms delay latency"),
			Map.entry("tps", "ticks per second server lag speed"),
			Map.entry("clock", "real time"),
			Map.entry("effects", "potions potion effects status effect timer"),
			Map.entry("keystrokes", "wasd keyboard mouse"),
			Map.entry("armor", "armour durability gear uku"),
			Map.entry("crystal_optimizer", "marlow marlows crystal optimizer end cpvp pvp"),
			Map.entry("anchor_optimizer", "hero heros anchor optimizer respawn glowstone cpvp pvp"),
			Map.entry("consumable_optimizer", "walksy consumable optimizer food eat golden apple gapple ping pvp"),
			Map.entry("shield_fixes", "walksy block sound pvp"),
			Map.entry("shield_status", "walksy shield statuses color broken disabled axe pvp"),
			Map.entry("totem_counter", "uku totems undying pops pvp"),
			Map.entry("shulker_tooltip", "shulker box tooltip preview inside chest"),
			Map.entry("hitboxes", "hit box combat f3 b aim red pvp"),
			Map.entry("skin_layers", "3d skin layers hat jacket"));

	private Icons() {}

	static String label(Module m) {
		return LABELS.getOrDefault(m.id, m.name);
	}

	/** The label and everything else the search should find this feature by. */
	static String words(Module m) {
		String words = label(m) + " " + WORDS.getOrDefault(m.id, "");
		return m.category == Module.Category.HUD ? words + " hud size bigger smaller" : words;
	}

	/** Paints the picture with its top left corner at x, y. Some of its lines have the second color. */
	static void paint(Paint paint, Module m, float x, float y, float size, int color, int second) {
		if (paint.hasIcon(m.id)) paint.icon(m.id, x, y, size, color, second);
		else paint.centered(m.name.substring(0, 1), x + size / 2, y + size / 2, size, true, color);
	}
}
