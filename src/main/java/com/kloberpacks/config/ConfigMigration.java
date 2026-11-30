package com.kloberpacks.config;

import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Upgrades older KloberPacks configuration documents to {@link KloberConfig#CURRENT_VERSION}.
 *
 * <p>The rules are explicit rather than "best effort", because a silently half-migrated file is worse
 * than a reset:
 * <ul>
 *   <li><b>1 → 2</b> — the v1 file stored armour as a flat {@code {"armour": {"helmet": "path"}}} map
 *       and presets as a list. v2 uses the target-id keyed {@code selections} map plus a
 *       {@code categories} map, and presets keyed by name. v1 texture strings were bare paths, so they
 *       become {@code stack:} references.</li>
 *   <li><b>2 → 3</b> — v3 adds {@code editor} preferences and the {@code baseline_packs} record of the
 *       player's own resource-pack ordering. Both are optional, so migration just inserts defaults.</li>
 * </ul>
 * Unknown future versions are passed through untouched: the loader then reads what it understands and
 * ignores the rest, which keeps a downgrade from destroying data.
 */
public final class ConfigMigration {
	private ConfigMigration() {
	}

	public static Map<String, Object> migrate(Map<String, Object> raw) {
		if (raw == null || raw.isEmpty()) {
			return new LinkedHashMap<>();
		}
		Map<String, Object> doc = new LinkedHashMap<>(raw);
		int version = detectVersion(doc);
		if (version < 2) {
			doc = fromV1(doc);
		}
		if (version < 3) {
			doc = fromV2(doc);
		}
		doc.put("version", KloberConfig.CURRENT_VERSION);
		return doc;
	}

	private static int detectVersion(Map<String, Object> doc) {
		if (doc.containsKey("version")) {
			return Json.integer(doc, "version", 1);
		}
		// The very first builds wrote no version field at all.
		return 1;
	}

	private static Map<String, Object> fromV1(Map<String, Object> doc) {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("version", 2);
		out.put("global_enabled", Json.bool(doc, "global_enabled", Json.bool(doc, "enabled", true)));

		Map<String, Object> categories = new LinkedHashMap<>();
		for (TextureCategory category : TextureCategory.values()) {
			categories.put(category.id(), true);
		}
		categories.putAll(Json.object(doc, "categories"));
		out.put("categories", categories);

		Map<String, Object> selections = new LinkedHashMap<>(Json.object(doc, "selections"));
		Map<String, Object> legacyArmour = Json.object(doc, "armour");
		for (Map.Entry<String, Object> entry : legacyArmour.entrySet()) {
			ArmourSlot slot = ArmourSlot.byId(entry.getKey());
			if (slot == null || selections.containsKey(ArmourSlot.targetId(slot))) {
				continue;
			}
			String path = String.valueOf(entry.getValue());
			if (path.isBlank() || "none".equals(path)) {
				continue;
			}
			Map<String, Object> selection = new LinkedHashMap<>();
			selection.put("texture", TextureRef.stack(path).key());
			selection.put("enabled", true);
			selections.put(ArmourSlot.targetId(slot), selection);
		}
		out.put("selections", selections);

		Object legacyPresets = doc.get("presets");
		Map<String, Object> presets = new LinkedHashMap<>(Json.object(doc, "presets"));
		if (legacyPresets instanceof List<?> list) {
			for (Object item : list) {
				if (!(item instanceof Map<?, ?> map)) {
					continue;
				}
				Map<String, Object> preset = cast(map);
				String name = Json.string(preset, "name", "");
				if (name.isEmpty()) {
					continue;
				}
				Map<String, Object> entries = new LinkedHashMap<>();
				Map<String, Object> armour = Json.object(preset, "armour");
				for (Map.Entry<String, Object> entry : armour.entrySet()) {
					ArmourSlot slot = ArmourSlot.byId(entry.getKey());
					if (slot == null) {
						continue;
					}
					Map<String, Object> selection = new LinkedHashMap<>();
					selection.put("texture", TextureRef.stack(String.valueOf(entry.getValue())).key());
					selection.put("enabled", true);
					entries.put(ArmourSlot.targetId(slot), selection);
				}
				Map<String, Object> converted = new LinkedHashMap<>();
				converted.put("scope", TextureCategory.ARMOUR.id());
				converted.put("base", "");
				converted.put("selections", entries);
				presets.putIfAbsent(name, converted);
			}
		}
		out.put("presets", presets);
		out.put("active_preset", Json.string(doc, "active_preset", ""));
		return out;
	}

	private static Map<String, Object> fromV2(Map<String, Object> doc) {
		Map<String, Object> out = new LinkedHashMap<>(doc);
		out.put("version", 3);
		if (!out.containsKey("editor")) {
			out.put("editor", KloberConfig.EditorPreferences.defaults().toJson());
		}
		if (!out.containsKey("baseline_packs")) {
			out.put("baseline_packs", new ArrayList<>());
			out.put("baseline_captured", false);
		}
		// v2 wrote selection entries under "ref"; v3 standardised on "texture".
		Map<String, Object> selections = Json.object(out, "selections");
		Map<String, Object> normalised = new LinkedHashMap<>();
		for (Map.Entry<String, Object> entry : selections.entrySet()) {
			if (entry.getValue() instanceof Map<?, ?> map) {
				Map<String, Object> selection = new LinkedHashMap<>(cast(map));
				Object ref = selection.remove("ref");
				if (ref != null && !selection.containsKey("texture")) {
					selection.put("texture", String.valueOf(ref));
				}
				selection.putIfAbsent("enabled", true);
				normalised.put(entry.getKey(), selection);
			}
		}
		out.put("selections", normalised);
		return out;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> cast(Map<?, ?> map) {
		return (Map<String, Object>) map;
	}
}
