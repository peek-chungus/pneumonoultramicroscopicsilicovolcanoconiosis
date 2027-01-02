package dev.pneumono.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Finds out which deaths of others were the player's doing, from what the server tells every game. The rule is the one of the game itself:
 * who hurt somebody last gets the kill if that was less than five seconds ago. Servers that only pretend that somebody dies, or that don't
 * say who hurt whom, mostly write it into the chat, so that counts too, if the two have just fought. Where anything is unclear there is no
 * kill, because somebody else's would be worse than a missed one. Times are in milliseconds.
 */
public final class KillCredit {
	/** Who did the damage, as far as the server says. Falls, fire and mobs are nobody. */
	public enum By { ME, OTHER_PLAYER, NOBODY }

	/** What {@link #lineAbout} says when it is not the number of somebody whom the player killed. */
	public static final int NOTHING = -1, MY_DEATH = -2;

	private static final long CREDIT = 5_000, FIGHT = 10_000, SAME_DEATH = 2_000, NEVER = Long.MIN_VALUE / 2;
	private static final int LONGEST = 256, MOST = 256;
	private static final Set<String> DEADLY = Set.of("killed", "slain", "shot", "murdered", "eliminated", "finished", "defeated", "destroyed", "executed", "assassinated", "blown", "exploded", "knocked", "thrown", "pushed",
			"kicked", "fireballed", "impaled", "skewered", "squashed", "squished", "pummeled", "stung", "smashed", "obliterated", "speared", "burnt", "burned", "doomed", "drowned", "fell", "died", "walked", "crushed", "frozen");
	private static final Set<String> KILLED = Set.of("killed", "slew", "slain", "eliminated", "murdered", "defeated", "finished", "destroyed", "executed");

	private static final class Fighter {
		private String name = "";
		private long mine = NEVER, hurt = NEVER, died = NEVER;
	}

	private final Map<Integer, Fighter> fighters = new HashMap<>();
	private long ownHurt = NEVER, ownDeath = NEVER;

	/** Somebody was hurt or hit. Mobs have no name that a line in chat could be about, so theirs is empty. */
	public void hurt(int id, String name, By by, long now) {
		if (fighters.size() > MOST) fighters.values().removeIf(f -> now - Math.max(f.hurt, f.died) > FIGHT);
		Fighter f = fighters.computeIfAbsent(id, i -> new Fighter());
		f.name = name;
		f.hurt = now;
		if (by == By.ME) f.mine = now;
		else if (by == By.OTHER_PLAYER) f.mine = NEVER;
	}

	/** The player hit somebody. Whether it did damage is not known yet. */
	public void hit(int id, String name, long now) {
		Fighter f = fighters.get(id);
		if (f != null && now - f.died < SAME_DEATH) return;
		hurt(id, name, By.NOBODY, now);
	}

	/** Somebody died in front of the player. Returns whether the player did that. */
	public boolean died(int id, long now) {
		Fighter f = fighters.get(id);
		return f != null && now - f.mine <= CREDIT && counts(f, now);
	}

	private static boolean counts(Fighter f, long now) {
		boolean fresh = now - f.died >= SAME_DEATH;
		f.died = now;
		f.mine = f.hurt = NEVER;
		return fresh;
	}

	public void ownHurt(long now) {
		ownHurt = now;
	}

	/** Returns whether this is a new death, and not one that the chat already told. */
	public boolean ownDeath(long now) {
		boolean fresh = now - ownDeath >= SAME_DEATH;
		ownDeath = now;
		ownHurt = NEVER;
		return fresh;
	}

	/** Entities have other numbers in another world. */
	public void newWorld() {
		fighters.clear();
	}

	/**
	 * A line that the server wrote, such as "Bob was slain by Alice". What players write has their name and a colon or an arrow in front.
	 *
	 * @param me the name of the player
	 * @return whom the player killed, or one of the two numbers above
	 */
	public int lineAbout(String text, String me, long now) {
		if (text.length() > LONGEST || me.isEmpty()) return NOTHING;
		String rest = afterTags(text);
		if (startsWithName(rest, me)) return now - ownHurt <= FIGHT && deadly(rest.substring(me.length())) && ownDeath(now) ? MY_DEATH : NOTHING;
		for (Map.Entry<Integer, Fighter> entry : fighters.entrySet()) {
			Fighter f = entry.getValue();
			if (f.name.isEmpty() || now - f.hurt > FIGHT || !text.contains(f.name)) continue;
			if (killedByMe(rest, f.name, me) && counts(f, now)) return entry.getKey();
		}
		return NOTHING;
	}

	private static boolean killedByMe(String rest, String name, String me) {
		if (startsWithName(rest, name)) {
			String how = rest.substring(name.length());
			int by = how.indexOf(" by ");
			return by >= 0 && deadly(how.substring(0, by)) && startsWithName(afterTags(how.substring(by + 4)), me);
		}
		if (!rest.startsWith("You ")) return false;
		int end = rest.indexOf(' ', 4);
		return end > 0 && KILLED.contains(rest.substring(4, end)) && startsWithName(afterTags(rest.substring(end)), name);
	}

	/** Only plain words, and one of them is about dying. */
	private static boolean deadly(String words) {
		int end = 0;
		while (end < words.length() && (Character.isLetter(words.charAt(end)) || words.charAt(end) == ' ' || words.charAt(end) == '\'')) end++;
		// The sentence may go on with something else, but a name with a colon after it is a player who writes.
		if (end < words.length() && ".,!([".indexOf(words.charAt(end)) < 0) return false;
		for (String word : words.substring(0, end).split(" ")) if (DEADLY.contains(word)) return true;
		return false;
	}

	/** Without ranks like [VIP] and little pictures in front of a name. */
	private static String afterTags(String text) {
		int at = 0;
		while (at < text.length()) {
			char c = text.charAt(at);
			if (c == '[' || c == '(') {
				int end = text.indexOf(c == '[' ? ']' : ')', at);
				if (end < 0) break;
				at = end + 1;
			} else if (c == '<' || Character.isLetterOrDigit(c) || c == '_') {
				break;
			} else {
				at++;
			}
		}
		return text.substring(at);
	}

	private static boolean startsWithName(String text, String name) {
		if (!text.startsWith(name)) return false;
		if (text.length() == name.length()) return true;
		char next = text.charAt(name.length());
		return !Character.isLetterOrDigit(next) && next != '_';
	}
}
