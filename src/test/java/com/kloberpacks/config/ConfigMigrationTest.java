package com.kloberpacks.config;

import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.Json;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Players keep configs across updates, so every older shape has to load without losing artwork. */
class ConfigMigrationTest {
	@Test
	void emptyInputStaysEmpty() {
		assertTrue(ConfigMigration.migrate(null).isEmpty());
		assertTrue(ConfigMigration.migrate(new LinkedHashMap<>()).isEmpty());
	}

	@Test
	void versionOneArmourMapBecomesTargetSelections() {
		Map<String, Object> v1 = new LinkedHashMap<>();
		v1.put("enabled", true);
		Map<String, Object> armour = new LinkedHashMap<>();
		armour.put("helmet", "minecraft:textures/entity/equipment/humanoid/diamond.png");
		armour.put("boots", "none");
		armour.put("bogus", "minecraft:x.png");
		v1.put("armour", armour);

		Map<String, Object> migrated = ConfigMigration.migrate(v1);
		assertEquals(3, Json.integer(migrated, "version", 0));
		Map<String, Object> selections = Json.object(migrated, "selections");
		assertTrue(selections.containsKey("armour.helmet"), selections.keySet().toString());
		assertFalse(selections.containsKey("armour.boots"), "the none placeholder is dropped");
		assertFalse(selections.containsKey("armour.bogus"));

		Map<String, Object> helmet = Json.object(selections, "armour.helmet");
		assertEquals(TextureRef.stack("minecraft:textures/entity/equipment/humanoid/diamond.png").key(),
				Json.string(helmet, "texture", ""));
		assertTrue(Json.bool(helmet, "enabled", false));
	}

	@Test
	void versionOnePresetListBecomesNamedPresets() {
		Map<String, Object> v1 = new LinkedHashMap<>();
		Map<String, Object> preset = new LinkedHashMap<>();
		preset.put("name", "Old style");
		Map<String, Object> armour = new LinkedHashMap<>();
		armour.put("chestplate", "minecraft:y.png");
		preset.put("armour", armour);
		v1.put("presets", List.of(preset, Map.of("nope", 1)));

		Map<String, Object> migrated = ConfigMigration.migrate(v1);
		Map<String, Object> presets = Json.object(migrated, "presets");
		assertTrue(presets.containsKey("Old style"), presets.keySet().toString());
		Map<String, Object> stored = Json.object(presets, "Old style");
		assertEquals("armour", Json.string(stored, "scope", ""));
		Map<String, Object> entries = Json.object(stored, "selections");
		assertTrue(entries.containsKey("armour.chestplate"));
	}

	@Test
	void versionTwoGainsEditorAndBaseline() {
		Map<String, Object> v2 = new LinkedHashMap<>();
		v2.put("version", 2);
		v2.put("global_enabled", false);
		Map<String, Object> selections = new LinkedHashMap<>();
		Map<String, Object> helmet = new LinkedHashMap<>();
		helmet.put("texture", TextureRef.stack("minecraft:a.png").key());
		helmet.put("enabled", true);
		selections.put("armour.helmet", helmet);
		v2.put("selections", selections);

		Map<String, Object> migrated = ConfigMigration.migrate(v2);
		assertEquals(3, Json.integer(migrated, "version", 0));
		assertFalse(Json.bool(migrated, "global_enabled", true));
		assertNotNull(migrated.get("editor"));
		assertNotNull(migrated.get("baseline_packs"));
		// v2 selections are already in the v3 shape.
		assertEquals(selections, Json.object(migrated, "selections"));
	}

	@Test
	void currentVersionIsLeftAlone() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		Map<String, Object> doc = config.toJson();
		Map<String, Object> migrated = ConfigMigration.migrate(doc);
		assertEquals(doc.get("selections"), migrated.get("selections"));
		assertEquals(3, Json.integer(migrated, "version", 0));
	}

	@Test
	void migratedDocumentsLoad() {
		Map<String, Object> v1 = new LinkedHashMap<>();
		Map<String, Object> armour = new LinkedHashMap<>();
		armour.put("leggings", "minecraft:z.png");
		v1.put("armour", armour);
		KloberConfig config = KloberConfig.fromJson(ConfigMigration.migrate(v1));
		assertTrue(config.hasSelection("armour.leggings"));
		assertEquals(TextureRef.stack("minecraft:z.png").key(), config.selection("armour.leggings").refKey());
		assertTrue(config.isTargetActive("armour.leggings"));
	}
}
