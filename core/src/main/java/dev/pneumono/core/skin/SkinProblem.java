package dev.pneumono.core.skin;

import java.io.IOException;

/** Something that the player should read. Its message is a whole sentence, and never contains the sign-in. */
public final class SkinProblem extends IOException {
	SkinProblem(String message) {
		super(message);
	}
}
