package com.kloberpacks.texture;

import java.util.Locale;

/**
 * The four armour rows of the customiser.
 *
 * <p>Minecraft renders helmet, chestplate and boots from a single shared sheet
 * ({@code textures/entity/equipment/humanoid/<material>.png}) while leggings get their own sheet
 * ({@code .../humanoid_leggings/<material>.png}). Because the three shared pieces read different
 * regions of the same file, KloberPacks composes one layer per row from the region of the chosen
 * texture that belongs to that row, and appends those layers to the vanilla equipment definitions.
 * The result is four genuinely independent selections.
 */
public enum ArmourSlot {
	HELMET("helmet", "Helmet", LayerType.HUMANOID, new Rect(0, 0, 32, 16)),
	CHESTPLATE("chestplate", "Chestplate", LayerType.HUMANOID, new Rect(16, 16, 56, 32)),
	LEGGINGS("leggings", "Leggings", LayerType.HUMANOID_LEGGINGS, new Rect(0, 0, 64, 32)),
	BOOTS("boots", "Boots", LayerType.HUMANOID, new Rect(0, 16, 16, 32));

	/** Which equipment layer group a slot belongs to. */
	public enum LayerType {
		HUMANOID("humanoid"),
		HUMANOID_LEGGINGS("humanoid_leggings");

		private final String folder;

		LayerType(String folder) {
			this.folder = folder;
		}

		public String folder() {
			return this.folder;
		}
	}

	/** A rectangle in the 64x32 model texture space the vanilla armour sheets are authored in. */
	public record Rect(int x0, int y0, int x1, int y1) {
		public int width() {
			return this.x1 - this.x0;
		}

		public int height() {
			return this.y1 - this.y0;
		}
	}

	private static final int MODEL_SPACE_WIDTH = 64;
	private static final int MODEL_SPACE_HEIGHT = 32;

	private final String id;
	private final String displayName;
	private final LayerType layerType;
	private final Rect modelRect;

	ArmourSlot(String id, String displayName, LayerType layerType, Rect modelRect) {
		this.id = id;
		this.displayName = displayName;
		this.layerType = layerType;
		this.modelRect = modelRect;
	}

	public String id() {
		return this.id;
	}

	public String displayName() {
		return this.displayName;
	}

	public LayerType layerType() {
		return this.layerType;
	}

	public Rect modelRect() {
		return this.modelRect;
	}

	public String translationKey() {
		return "kloberpacks.armour." + this.id;
	}

	/**
	 * Scales the model-space rectangle into an actual sheet. Community armour sheets are frequently
	 * 128x64 or 256x128 upscales of the vanilla 64x32 layout, so the crop has to follow the source
	 * resolution rather than assume vanilla dimensions.
	 *
	 * @return the crop rectangle in pixel coordinates of a {@code sheetWidth x sheetHeight} texture
	 */
	public Rect pixelRect(int sheetWidth, int sheetHeight) {
		int x0 = clamp(Math.round((float) this.modelRect.x0() * sheetWidth / MODEL_SPACE_WIDTH), 0, sheetWidth);
		int y0 = clamp(Math.round((float) this.modelRect.y0() * sheetHeight / MODEL_SPACE_HEIGHT), 0, sheetHeight);
		int x1 = clamp(Math.round((float) this.modelRect.x1() * sheetWidth / MODEL_SPACE_WIDTH), x0, sheetWidth);
		int y1 = clamp(Math.round((float) this.modelRect.y1() * sheetHeight / MODEL_SPACE_HEIGHT), y0, sheetHeight);
		return new Rect(x0, y0, x1, y1);
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	public static ArmourSlot byId(String value) {
		if (value == null) {
			return null;
		}
		String needle = value.toLowerCase(Locale.ROOT);
		for (ArmourSlot slot : values()) {
			if (slot.id.equals(needle)) {
				return slot;
			}
		}
		return null;
	}

	/** Target id used in the configuration for this row. */
	public static String targetId(ArmourSlot slot) {
		return "armour." + slot.id();
	}
}
