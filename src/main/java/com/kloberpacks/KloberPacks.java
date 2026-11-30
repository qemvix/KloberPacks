package com.kloberpacks;

/**
 * Shared, Minecraft-free identity for the mod.
 *
 * <p>Everything in {@code com.kloberpacks} (this source set) is deliberately independent of the
 * Minecraft client classes so that the model, configuration, planning and pixel-editing logic can be
 * unit tested without a game runtime. Minecraft-facing code lives in {@code com.kloberpacks.client}.
 */
public final class KloberPacks {
	public static final String MOD_ID = "kloberpacks";
	public static final String MOD_NAME = "KloberPacks";

	/** Bumped when the on-disk layout or the generated pack structure changes. */
	public static final String PACK_GENERATOR = "KloberPacks";

	private KloberPacks() {
	}
}
