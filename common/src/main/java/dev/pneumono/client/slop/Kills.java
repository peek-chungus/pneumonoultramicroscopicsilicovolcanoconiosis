package dev.pneumono.client.slop;

import dev.pneumono.client.BackgroundJobs;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.ClassArchive;
import dev.pneumono.core.KillCredit;
import dev.pneumono.core.KillCredit.By;
import dev.pneumono.core.PlayStats;
import dev.pneumono.core.PlayStats.Count;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.io.IOException;
import java.time.LocalDate;

/**
 * Hears what the server tells about fights, for {@link KillEffects} and for the player's own numbers, which the launcher shows. It only
 * listens. Render thread only.
 */
public final class Kills {
	private static final byte DIED = 3, TOTEM = 35;
	private static final long SECOND = 1_000_000_000L, SAVE = 60 * SECOND;
	/** A tick that took longer was a computer that slept. */
	private static final long LONGEST = 10 * SECOND;

	private static final KillCredit CREDIT = new KillCredit();
	private static final PlayStats STATS = new PlayStats(ClassArchive.FOLDER.resolve("stats.json"));

	private static ClientLevel level;
	/** Kills of players since the last death. */
	private static int streak;
	private static long lastTick, played, lastSave;
	private static boolean cannotSave;

	private Kills() {}

	private static long now() {
		return System.nanoTime() / 1_000_000;
	}

	/** Players on the server. The ones that only a plugin made, such as shopkeepers, are not in its list. */
	private static boolean player(Entity entity) {
		ClientPacketListener server = Minecraft.getInstance().getConnection();
		return entity instanceof Player && entity != Minecraft.getInstance().player && server != null && server.getPlayerInfo(entity.getUUID()) != null;
	}

	private static boolean monster(Entity entity) {
		return entity instanceof Enemy && Modules.KILL_EFFECTS.on() && Modules.KILL_EFFECTS.mobs.get();
	}

	private static String name(Entity entity) {
		return entity instanceof Player ? entity.getScoreboardName() : "";
	}

	public static void hit(Entity entity) {
		if (!PneumonoClient.BASELINE && player(entity)) CREDIT.hit(entity.getId(), name(entity), now());
	}

	public static void damage(ClientboundDamageEventPacket packet) {
		LocalPlayer me = Minecraft.getInstance().player;
		ClientLevel level = Minecraft.getInstance().level;
		if (PneumonoClient.BASELINE || me == null || level == null) return;
		if (packet.entityId() == me.getId()) {
			CREDIT.ownHurt(now());
			return;
		}
		Entity hurt = level.getEntity(packet.entityId());
		if (hurt == null || !player(hurt) && !monster(hurt)) return;
		int cause = packet.sourceCauseId();
		// Someone too far away to be seen may have been a player.
		By by = cause == me.getId() ? By.ME : cause < 0 || level.getEntity(cause) instanceof Entity other && !(other instanceof Player) ? By.NOBODY : By.OTHER_PLAYER;
		CREDIT.hurt(hurt.getId(), name(hurt), by, now());
	}

	public static void event(Entity entity, byte event) {
		if (PneumonoClient.BASELINE || entity == null) return;
		if (event == TOTEM && entity == Minecraft.getInstance().player) STATS.add(LocalDate.now(), Count.TOTEMS, 1);
		if (event == DIED && CREDIT.died(entity.getId(), now())) killed(entity);
	}

	public static void ownDeath() {
		if (!PneumonoClient.BASELINE && CREDIT.ownDeath(now())) died();
	}

	/** A line in chat that the server wrote itself. */
	public static void line(Component message) {
		LocalPlayer me = Minecraft.getInstance().player;
		ClientLevel level = Minecraft.getInstance().level;
		if (PneumonoClient.BASELINE || me == null || level == null) return;
		String text = message.getString();
		int victim = CREDIT.lineAbout(text, me.getScoreboardName(), now());
		if (victim == KillCredit.MY_DEATH) died();
		else if (victim != KillCredit.NOTHING) killed(level.getEntity(victim));
	}

	/** @param who who it was, or null if they are already gone */
	private static void killed(Entity who) {
		if (who == null || who instanceof Player) {
			LocalDate today = LocalDate.now();
			streak++;
			STATS.add(today, Count.KILLS, 1);
			STATS.add(today, Count.STREAK, streak);
			if (streak % KillEffects.ACE == 0) STATS.add(today, Count.ACES, 1);
		}
		Modules.KILL_EFFECTS.killed(who);
	}

	private static void died() {
		STATS.add(LocalDate.now(), Count.DEATHS, 1);
		streak = 0;
		Modules.KILL_EFFECTS.died();
	}

	public static void tick(Minecraft minecraft) {
		if (PneumonoClient.BASELINE) return;
		long now = System.nanoTime(), passed = now - lastTick;
		lastTick = now;
		if (minecraft.level != level) {
			level = minecraft.level;
			CREDIT.newWorld();
			if (level == null) saveSoon(now);
			return;
		}
		if (level == null || minecraft.isPaused()) return;
		if (passed < LONGEST) played += passed;
		if (played >= SECOND) {
			STATS.add(LocalDate.now(), Count.SECONDS, played / SECOND);
			played %= SECOND;
		}
		if (now - lastSave > SAVE) saveSoon(now);
	}

	/** On another thread, because a slow disk would stop the picture. */
	private static void saveSoon(long now) {
		lastSave = now;
		BackgroundJobs.start("stats", Kills::save);
	}

	public static void save() {
		try {
			STATS.save();
			cannotSave = false;
		} catch (IOException | RuntimeException e) {
			if (!cannotSave) PneumonoClient.LOGGER.warn("Could not save how long you played", e);
			cannotSave = true;
		}
	}
}
