package com.kloberpacks.resourcepack;

import com.kloberpacks.texture.ArmourSlot;

import java.util.Locale;

/**
 * Path conventions for the generated pack. Everything is derived here so the planner, the writer and
 * the exporter cannot disagree about where a file lives.
 */
public final class ResourcePackLayout {
	public static final String GENERATED_FOLDER_NAME = "KloberPacks Generated";
	public static final String GENERATED_ZIP_NAME = "KloberPacks-Generated.zip";
	public static final String NAMESPACE = "kloberpacks";
	public static final String VANILLA_NAMESPACE = "minecraft";

	/** Equipment sheets for every material live under this folder, in every namespace. */
	public static final String EQUIPMENT_TEXTURE_ROOT = "textures/entity/equipment/";
	public static final String CUSTOM_TEXTURE_PATH = "textures/custom/";

	private ResourcePackLayout() {
	}

	/** {@code minecraft:textures/item/bow.png} to {@code assets/minecraft/textures/item/bow.png}. */
	public static String archivePath(String identifier) {
		String[] parts = split(identifier);
		return "assets/" + parts[0] + "/" + parts[1];
	}

	/** The inverse of {@link #archivePath(String)}; returns {@code null} for non-asset paths. */
	public static String identifierFromArchive(String archivePath) {
		if (archivePath == null || !archivePath.startsWith("assets/")) {
			return null;
		}
		String rest = archivePath.substring("assets/".length());
		int slash = rest.indexOf('/');
		if (slash <= 0 || slash == rest.length() - 1) {
			return null;
		}
		return rest.substring(0, slash) + ":" + rest.substring(slash + 1);
	}

	/**
	 * {@code assets/minecraft/textures/entity/equipment/humanoid/diamond.png} - the sheet vanilla already
	 * reads for that material, which is what the generated pack replaces for per-piece armour overrides.
	 */
	public static String equipmentSheetArchivePath(String material, ArmourSlot.LayerType type) {
		return "assets/" + VANILLA_NAMESPACE + "/" + EQUIPMENT_TEXTURE_ROOT + type.folder() + "/"
				+ sanitise(material) + ".png";
	}

	/** The resource identifier for {@link #equipmentSheetArchivePath(String, ArmourSlot.LayerType)}. */
	public static String equipmentSheetIdentifier(String material, ArmourSlot.LayerType type) {
		return VANILLA_NAMESPACE + ":" + EQUIPMENT_TEXTURE_ROOT + type.folder() + "/" + sanitise(material)
				+ ".png";
	}

	/** Where the pixel editor writes a saved texture inside the generated pack. */
	public static String customTextureArchivePath(String name) {
		return "assets/" + NAMESPACE + "/" + CUSTOM_TEXTURE_PATH + sanitise(name) + ".png";
	}

	public static String customTextureId(String name) {
		return NAMESPACE + ":" + CUSTOM_TEXTURE_PATH + sanitise(name) + ".png";
	}

	/** {@code ns:path}; returns a two-element array and never throws on malformed input. */
	public static String[] split(String identifier) {
		if (identifier == null) {
			return new String[]{VANILLA_NAMESPACE, ""};
		}
		int colon = identifier.indexOf(':');
		if (colon <= 0) {
			return new String[]{VANILLA_NAMESPACE, identifier};
		}
		return new String[]{identifier.substring(0, colon), identifier.substring(colon + 1)};
	}

	public static boolean isIdentifier(String value) {
		if (value == null || !value.contains(":")) {
			return false;
		}
		String[] parts = split(value);
		return matches(parts[0], "a-z0-9_.-/") && parts[1].chars()
				.allMatch(c -> isAllowed((char) c, "a-z0-9_./-"));
	}

	/** Minecraft only accepts lowercase [a-z0-9_./-] in paths; anything else is folded away. */
	public static String sanitise(String name) {
		String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
		StringBuilder out = new StringBuilder(lower.length());
		for (int i = 0; i < lower.length(); i++) {
			char c = lower.charAt(i);
			out.append(isAllowed(c, "a-z0-9_./-") ? c : '_');
		}
		String result = collapseSeparators(out.toString());
		result = trimSlashes(result);
		result = trimSeparators(result);
		if (result.length() > 48) {
			result = result.substring(0, 48);
			result = trimSeparators(result);
		}
		return result.isEmpty() ? "untitled" : result;
	}

	/** Runs of separators become one, so "My  Bow" is "my_bow" rather than "my__bow". */
	private static String collapseSeparators(String value) {
		StringBuilder out = new StringBuilder(value.length());
		char previous = 0;
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			boolean separator = c == '_' || c == '.' || c == '-';
			if (separator && (previous == '_' || previous == '.' || previous == '-')) {
				continue;
			}
			out.append(c);
			previous = c;
		}
		String collapsed = out.toString();
		while (collapsed.contains("//")) {
			collapsed = collapsed.replace("//", "/");
		}
		return collapsed;
	}

	private static String trimSeparators(String value) {
		int start = 0;
		int end = value.length();
		while (start < end && (value.charAt(start) == '_' || value.charAt(start) == '/')) {
			start++;
		}
		while (end > start && (value.charAt(end - 1) == '_' || value.charAt(end - 1) == '/')) {
			end--;
		}
		return value.substring(start, end);
	}

	private static String trimSlashes(String value) {
		int start = 0;
		int end = value.length();
		while (start < end && value.charAt(start) == '/') {
			start++;
		}
		while (end > start && value.charAt(end - 1) == '/') {
			end--;
		}
		return value.substring(start, end);
	}

	private static boolean matches(String value, String allowed) {
		if (value.isEmpty()) {
			return false;
		}
		for (int i = 0; i < value.length(); i++) {
			if (!isAllowed(value.charAt(i), allowed)) {
				return false;
			}
		}
		return true;
	}

	private static boolean isAllowed(char c, String extra) {
		if (c >= 'a' && c <= 'z') {
			return true;
		}
		if (c >= '0' && c <= '9') {
			return true;
		}
		return extra.indexOf(c) >= 0;
	}
}
