package dev.pneumono.client.shots;

import java.nio.file.Path;

/** One screenshot. @param time when it was saved, in milliseconds since 1970 */
public record Shot(Path file, long time) {
	public String name() {
		return file.getFileName().toString();
	}
}
