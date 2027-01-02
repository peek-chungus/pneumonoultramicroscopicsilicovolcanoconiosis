package dev.pneumono.client;

import dev.pneumono.core.Loudness;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.Musics;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Another sound for clicks in every menu, and quiet music while no world is open. The music note on the title screen switches the music. */
public final class MenuSounds extends Module {
	/** Recordings of keyboards. Each has a few takes, of which the game picks one for every click. */
	public enum Click {
		CREAMY, DEEP, SOFT, SNAPPY;

		private final SoundEvent sound = event("click_" + name().toLowerCase(Locale.ROOT));
	}

	/** As loud as the game's own click. */
	private static final float STRENGTH = 0.5F;
	/** It starts soon, and the next piece a few seconds after the last one. */
	private static final Music OURS = new Music(Holder.direct(event("menu_music")), 20, 100, true);

	public final Setting.Bool clicks = add(new Setting.Bool("clicks", "New click sound", true));
	public final Setting.Choice<Click> click = add(new Setting.Choice<>("click", "Which one", Click.CREAMY));
	public final Setting.Num clickLoudness = add(new Setting.Num("click_loudness", "Click loudness (%)", 70, 10, 100, Loudness.STEP));
	public final Setting.Bool music = add(new Setting.Bool("music", "Music in the menus", true));
	public final Setting.Num musicLoudness = add(new Setting.Num("music_loudness", "Music loudness (%)", 60, 10, 100, Loudness.STEP));

	MenuSounds() {
		super("menu_sounds", "Menu sounds", "A softer click in every menu, and quiet music on the title screen. This is an experiment. The music note on the title screen switches the music", Category.VISUAL, true);
	}

	private static SoundEvent event(String name) {
		return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("pneumono", name));
	}

	@Override
	public List<Setting<?>> shownSettings() {
		List<Setting<?>> shown = new ArrayList<>(settings());
		if (!clicks.get()) shown.removeAll(List.of(click, clickLoudness));
		if (!music.get()) shown.remove(musicLoudness);
		return shown;
	}

	/** What to play instead of this sound, which is the same one unless it is the game's click. */
	public SoundInstance instead(SoundInstance sound) {
		if (!on() || !clicks.get() || !sound.getIdentifier().equals(SoundEvents.UI_BUTTON_CLICK.value().location())) return sound;
		return new SimpleSoundInstance(click.get().sound.location(), SoundSource.UI, STRENGTH * Loudness.strength(clickLoudness.get()), 1, SoundInstance.createUnseededRandom(),
				false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
	}

	/** What to play instead of this music, which is the same one unless it is that of the menus. Null for none. */
	public Music instead(Music playing) {
		if (!on() || playing != Musics.MENU) return playing;
		return music.get() ? OURS : null;
	}

	/** How loud the music of the menus is, of what the game would play it with. */
	public float musicStrength(float strength) {
		return plays(Minecraft.getInstance()) ? strength * Loudness.strength(musicLoudness.get()) : strength;
	}

	private boolean plays(Minecraft minecraft) {
		return on() && music.get() && minecraft.level == null;
	}

	/** Whether our music can be heard right now. */
	public boolean playing(Minecraft minecraft) {
		return minecraft.getMusicManager().isPlayingMusic(OURS);
	}

	/** The music note was clicked. */
	public void switchMusic() {
		music.toggle();
		PneumonoClient.save();
		Minecraft minecraft = Minecraft.getInstance();
		// The game would wait a few seconds.
		if (plays(minecraft)) minecraft.getMusicManager().startPlaying(OURS);
		else tick(minecraft);
	}

	/** The game only changes its music when the next piece begins, so what should not play any more is stopped here. */
	void tick(Minecraft minecraft) {
		MusicManager playing = minecraft.getMusicManager();
		if (playing(minecraft) ? !plays(minecraft) : on() && playing.isPlayingMusic(Musics.MENU)) playing.stopPlaying();
	}
}
