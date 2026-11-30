package com.kloberpacks.presets;

import com.kloberpacks.util.Json;
import com.kloberpacks.util.Log;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads (and writes) {@code assets/kloberpacks/presets/presets.json}. */
public final class PresetManifest {
	public static final String RESOURCE_PATH = "assets/kloberpacks/presets/presets.json";

	private final List<PresetDefinition> presets;

	private PresetManifest(List<PresetDefinition> presets) {
		this.presets = List.copyOf(presets);
	}

	public static PresetManifest empty() {
		return new PresetManifest(List.of());
	}

	/**
	 * @param json manifest text; malformed input yields an empty manifest plus a log line rather than
	 *             an exception, because a broken manifest must not stop the mod from loading
	 */
	public static PresetManifest parse(String json) {
		if (json == null || json.isBlank()) {
			return empty();
		}
		List<PresetDefinition> parsed = new ArrayList<>();
		try {
			Map<String, Object> root = Json.parseObject(json);
			for (Object value : Json.array(root, "presets")) {
				if (value instanceof Map<?, ?> map) {
					@SuppressWarnings("unchecked")
					Map<String, Object> entry = (Map<String, Object>) map;
					PresetDefinition definition = PresetDefinition.fromJson(entry);
					if (definition != null) {
						parsed.add(definition);
					}
				}
			}
		} catch (RuntimeException e) {
			Log.get().error("Preset manifest is invalid, presets will be unavailable: {}", e.getMessage());
			return empty();
		}
		return new PresetManifest(parsed);
	}

	public List<PresetDefinition> presets() {
		return this.presets;
	}

	public PresetDefinition byId(String id) {
		if (id == null || id.isEmpty()) {
			return null;
		}
		for (PresetDefinition definition : this.presets) {
			if (definition.id().equals(id)) {
				return definition;
			}
		}
		return null;
	}

	public String toJson() {
		List<Object> entries = new ArrayList<>();
		for (PresetDefinition definition : this.presets) {
			entries.add(definition.toJson());
		}
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("presets", entries);
		return Json.write(root);
	}
}
