package dev.pneumono.core;

import java.nio.charset.StandardCharsets;

/**
 * A setup as most players have it. The code of a {@link Setup} only holds what is different from it, which makes it short. This does
 * not have to follow the client: a feature that is not in it only makes codes a few letters longer. Never change it, because that
 * would break every code out there.
 */
final class UsualSetup {
	static final byte[] TEXT = """
			fast_world_load enabled=1 warm_up=1
			smooth_motion enabled=1
			low_latency enabled=1
			fewer_freezes enabled=1
			quick_start enabled=1
			crowds enabled=1
			fast_drawing enabled=1
			fast_worlds enabled=1
			background_fps enabled=1 limit=30
			particles enabled=0 amount=50
			zoom enabled=1 factor=4 smooth=0.15 scroll=1
			fullbright enabled=0 strength=100
			crosshair enabled=0 shape=CROSS size=4 thickness=2 gap=1 dot=0 outline_size=0 dynamic=0 red=0 green=255 blue=0 opacity=100
			sprint_toggle enabled=0 always=0 sneak=0 status=0
			clear_view enabled=0 low_fire=1 drop=0.3 no_explosions=1 totem=50 totem_particles=50 shield=70 sword=70 no_explosion_sounds=0 no_particles=0
			block_outline enabled=0 red=255 green=255 blue=255 alpha=200 hidden_edges=0
			motion_blur enabled=0 strength=15
			no_fog enabled=1
			fog enabled=0 distance=75 start=25 custom_color=0 red=170 green=200 blue=255 thinner=0
			capes enabled=0 design=VOLCANO elytra=1 animated=1
			sidebar_and_chat enabled=0 hide_sidebar=0 sidebar_size=80 sidebar_left=0 sidebar_down=0 raise_chat=0 long_chat=1
			screenshots enabled=1 sound=1 loudness=50 seconds=4
			keep_playing enabled=1 cover=15
			auto_clicker enabled=0 click=LEFT pause=0.65 spread=0 full_strength=0 hold=0 tabbed_out=1 minutes=0 save_tool=1 stop_hurt=0
			name_changer enabled=0
			anti_drop enabled=0
			freelook enabled=0 toggle=0
			freecam enabled=0 speed=12 blocks=1 hurt=1
			saturation enabled=0
			armor enabled=0
			title_screen enabled=1 theme=OBSIDIAN font=SMOOTH game_buttons=1 animated=1 moving=1
			crystal_optimizer enabled=0
			anchor_optimizer enabled=0
			consumable_optimizer enabled=0
			shield_fixes enabled=0
			shield_status enabled=0
			hitboxes enabled=0
			totem_counter enabled=0
			effects enabled=0
			shulker_tooltip enabled=0
			skin_layers enabled=0
			fps enabled=1 position=auto scale=1 background=1 low=0
			cps enabled=0 position=auto scale=1 background=1
			coordinates enabled=0 position=auto scale=1 background=1
			ping enabled=1 position=auto scale=1 background=1
			tps enabled=0 position=auto scale=1 background=1
			clock enabled=0 position=auto scale=1 background=1
			keystrokes enabled=0 position=auto scale=1 background=0 mouse=1 clicks=1 space=1
			items enabled=0 position=auto scale=1 background=1 totems=1 golden_apples=1 pearls=1 arrows=1
			sprint_status enabled=1 position=auto scale=1 background=1
			""".getBytes(StandardCharsets.UTF_8);

	private UsualSetup() {}
}
