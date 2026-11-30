package com.kloberpacks.texture;

import java.util.Locale;

/** The six sidebar categories of the Texture Customizer. */
public enum TextureCategory {
	ARMOUR("armour", "Armour", "Choose your armour style"),
	TOOLS("tools", "Tools", "Pickaxe, axe, shovel, hoe and friends"),
	WEAPONS("weapons", "Weapons", "Swords, bows, tridents and maces"),
	BLOCKS("blocks", "Blocks", "Terrain and block model textures"),
	ITEMS("items", "Items", "Everything that sits in an inventory slot"),
	MISC("misc", "Misc", "Particles, GUI, environment and entity textures");

	private final String id;
	private final String displayName;
	private final String subtitle;

	TextureCategory(String id, String displayName, String subtitle) {
		this.id = id;
		this.displayName = displayName;
		this.subtitle = subtitle;
	}

	public String id() {
		return this.id;
	}

	public String displayName() {
		return this.displayName;
	}

	public String subtitle() {
		return this.subtitle;
	}

	public String translationKey() {
		return "kloberpacks.category." + this.id;
	}

	public static TextureCategory byId(String value) {
		if (value == null) {
			return null;
		}
		String needle = value.toLowerCase(Locale.ROOT);
		for (TextureCategory category : values()) {
			if (category.id.equals(needle)) {
				return category;
			}
		}
		return null;
	}
}
