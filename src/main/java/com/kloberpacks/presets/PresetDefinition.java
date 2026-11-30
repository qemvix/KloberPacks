package com.kloberpacks.presets;

import com.kloberpacks.util.ColourUtil;
import com.kloberpacks.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One of the texture-pack presets that ships with KloberPacks.
 *
 * <p>A preset is a real, standard resource-pack archive. KloberPacks mounts it as a resource pack when
 * it is applied and indexes its contents so individual textures inside it can be picked for other
 * slots as well. Nothing about the archive is rewritten.
 *
 * @param id          stable key stored in the config, e.g. {@code swight}
 * @param name        display name in the preset bar
 * @param author      credit line, shown in the tooltip
 * @param archive     file name inside {@code assets/kloberpacks/presets/}
 * @param accentArgb  UI accent for the preset chip
 * @param note        short description
 * @param highlights  folders the preset is known to change, used for the "affects" line
 */
public record PresetDefinition(String id, String name, String author, String archive, int accentArgb,
		String note, List<String> highlights) {

	public PresetDefinition {
		highlights = highlights == null ? List.of() : List.copyOf(highlights);
	}

	public static PresetDefinition fromJson(Map<String, Object> map) {
		String id = Json.string(map, "id", "").trim();
		if (id.isEmpty()) {
			return null;
		}
		Integer parsedAccent = ColourUtil.tryParseHex(Json.string(map, "accent", "#8B5CF6"));
		int accent = parsedAccent == null ? 0xFF8B5CF6 : parsedAccent;
		List<String> highlights = new ArrayList<>();
		for (Object value : Json.array(map, "highlights")) {
			if (value != null) {
				highlights.add(String.valueOf(value));
			}
		}
		return new PresetDefinition(id,
				Json.string(map, "name", id),
				Json.string(map, "author", ""),
				Json.string(map, "archive", id + ".zip"),
				accent,
				Json.string(map, "note", ""),
				highlights);
	}

	public Map<String, Object> toJson() {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("id", this.id);
		map.put("name", this.name);
		map.put("author", this.author);
		map.put("archive", this.archive);
		map.put("accent", ColourUtil.toHex(this.accentArgb));
		map.put("note", this.note);
		map.put("highlights", new ArrayList<Object>(this.highlights));
		return map;
	}

	/** Pack id Minecraft uses once the archive sits in the resource-pack folder. */
	public String mountedPackName() {
		return "KloberPacks Preset - " + this.name.replaceAll("[^A-Za-z0-9 _.-]", "") + ".zip";
	}

	/**
	 * Minecraft's repository ids for folder-sourced packs are {@code file/<name>} for archives and
	 * {@code folder/<name>} for directories, but the exact spelling has moved between releases, so the
	 * runtime resolves presets by suffix instead of trusting a constant.
	 */
	public boolean matchesPackId(String packId) {
		if (packId == null) {
			return false;
		}
		String needle = mountedPackName();
		return packId.equals(needle) || packId.endsWith("/" + needle)
				|| packId.equals("file/" + needle) || packId.equals("folder/" + needle);
	}
}
