package dev.pneumono.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Reads one switch from the file of {@link Config}, for code that runs before the game's libraries can be used. So this has to do without the one that reads JSON. */
public final class EarlySwitch {
	private EarlySwitch() {}

	/** Whether the player switched off this module. Problems with the file are left for later. */
	public static boolean turnedOff(Path file, String module) {
		try {
			return Files.exists(file) && Pattern.compile("\"" + module + "\"\\s*:\\s*\\{[^{}]*\"enabled\"\\s*:\\s*false\\b").matcher(Files.readString(file)).find();
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}
}
