package com.kloberpacks.config;

import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.texture.TextureRef;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Four independent enablement levels (global, category, selection, per-row) plus user presets and
 * persistence. A wrong answer here silently disables the player's artwork, so it is tested directly.
 */
class KloberConfigTest {
	@Test
	void defaultsAreSane() {
		KloberConfig config = KloberConfig.createDefault();
		assertTrue(config.isGlobalEnabled());
		assertEquals(3, config.configVersion());
		assertTrue(config.selections().isEmpty());
		assertTrue(config.presets().isEmpty());
		assertEquals("", config.activePreset());
		assertNotNull(config.editor());
	}

	@Test
	void missingSelectionReadsBackAsNone() {
		KloberConfig config = KloberConfig.createDefault();
		KloberConfig.Selection selection = config.selection("armour.helmet");
		assertNotNull(selection);
		assertTrue(TextureRef.parse(selection.refKey()).isNone());
		assertFalse(config.hasSelection("armour.helmet"));
	}

	@Test
	void selectionStoresAndClears() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:textures/a.png").key(), true);
		assertTrue(config.hasSelection("armour.helmet"));
		assertTrue(config.isTargetActive("armour.helmet"));

		config.setSelection("armour.helmet", TextureRef.NONE_KEY, true);
		assertFalse(config.hasSelection("armour.helmet"));
		assertFalse(config.isTargetActive("armour.helmet"));
	}

	@Test
	void globalSwitchDisablesEverythingButKeepsSelections() {
		// isTargetActive is the only place the four enablement levels combine.
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		config.setGlobalEnabled(false);
		assertFalse(config.isTargetActive("armour.helmet"));
		// hasAnyEnabledSelection reports the player's own choices independently of the master switch, so
		// the sidebar badge still shows what would come back when custom textures are turned on again.
		assertTrue(config.hasAnyEnabledSelection(TextureCategory.ARMOUR));
		assertTrue(config.hasSelection("armour.helmet"), "selections must survive a global toggle");

		config.setGlobalEnabled(true);
		assertTrue(config.isTargetActive("armour.helmet"));
	}

	@Test
	void categorySwitchDisablesOnlyItsOwnTargets() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		config.setSelection("tools.pickaxe", TextureRef.stack("minecraft:b.png").key(), true);
		config.setCategoryEnabled(TextureCategory.ARMOUR, false);

		assertFalse(config.isTargetActive("armour.helmet"));
		assertTrue(config.isTargetActive("tools.pickaxe"));
		assertTrue(config.hasAnyEnabledSelection(TextureCategory.ARMOUR));
		assertTrue(config.hasAnyEnabledSelection(TextureCategory.TOOLS));

		config.setCategoryEnabled(TextureCategory.ARMOUR, true);
		assertTrue(config.isTargetActive("armour.helmet"));
	}

	@Test
	void perTargetSwitchIsIndependentOfItsNeighbours() {
		KloberConfig config = KloberConfig.createDefault();
		for (ArmourSlot slot : ArmourSlot.values()) {
			config.setSelection(ArmourSlot.targetId(slot), TextureRef.stack("minecraft:" + slot.id() + ".png").key(),
					true);
		}
		config.setSelectionEnabled(ArmourSlot.targetId(ArmourSlot.LEGGINGS), false);

		assertTrue(config.isTargetActive(ArmourSlot.targetId(ArmourSlot.HELMET)));
		assertTrue(config.isTargetActive(ArmourSlot.targetId(ArmourSlot.BOOTS)));
		assertFalse(config.isTargetActive(ArmourSlot.targetId(ArmourSlot.LEGGINGS)));
		assertEquals(3, config.activeTargetIds().size());
		assertTrue(config.hasSelection(ArmourSlot.targetId(ArmourSlot.LEGGINGS)),
				"a disabled selection is still remembered");
	}

	@Test
	void enabledFlagSurvivesARefUpdate() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		config.setSelectionEnabled("armour.helmet", false);
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:b.png").key(),
				config.selection("armour.helmet").enabled());
		assertFalse(config.selection("armour.helmet").enabled());
		assertFalse(config.isTargetActive("armour.helmet"));
	}

	@Test
	void userPresetsAddRenameDelete() {
		KloberConfig config = KloberConfig.createDefault();
		Map<String, KloberConfig.Selection> selections = new LinkedHashMap<>();
		selections.put("armour.helmet", KloberConfig.Selection.of(TextureRef.stack("minecraft:a.png").key()));
		assertTrue(config.addPreset(new KloberConfig.UserPreset("Look A", "armour", selections, "tokyo_ghoul")));

		KloberConfig.UserPreset stored = config.preset("Look A");
		assertNotNull(stored);
		assertEquals("tokyo_ghoul", stored.basePreset());
		assertEquals(1, stored.selections().size());
		assertTrue(stored.covers(TextureCategory.ARMOUR));
		assertFalse(stored.covers(TextureCategory.BLOCKS));
		assertTrue(config.hasPreset("Look A"));

		assertFalse(config.addPreset(new KloberConfig.UserPreset("Look A", "armour", selections, "")),
				"duplicate names must not silently overwrite");
		assertTrue(config.renamePreset("Look A", "Look B"));
		assertNull(config.preset("Look A"));
		assertTrue(config.hasPreset("Look B"));
		assertTrue(config.deletePreset("Look B"));
		assertFalse(config.deletePreset("Look B"));
	}

	@Test
	void activeTargetIdsReportsOnlyActiveOnes() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		config.setSelection("armour.boots", TextureRef.stack("minecraft:b.png").key(), false);
		config.setSelection("items.apple", TextureRef.stack("minecraft:c.png").key(), true);
		assertEquals(2, config.activeTargetIds().size());
		assertFalse(config.activeTargetIds().contains("armour.boots"));
	}

	@Test
	void snapshotIsScopedByCategory() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		config.setSelection("items.apple", TextureRef.stack("minecraft:b.png").key(), true);

		assertEquals(1, config.snapshotSelections(TextureCategory.ARMOUR).size());
		assertEquals(2, config.snapshotSelections(null).size(), "null scope means everything");
	}

	@Test
	void jsonRoundTripPreservesEverything() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.preset("tokyo_ghoul", "minecraft:x.png").key(), true);
		config.setSelection("armour.boots", TextureRef.custom("kloberpacks:custom/b.png").key(), false);
		config.setSelection("blocks.stone", TextureRef.pack("p1", "minecraft:s.png").key(), true);
		config.setCategoryEnabled(TextureCategory.TOOLS, false);
		config.setGlobalEnabled(true);
		config.setActivePreset("tokyo_ghoul");
		config.setBaselineResourcePacks(java.util.List.of("vanilla", "p1"));
		Map<String, KloberConfig.Selection> selections = new LinkedHashMap<>(config.selections());
		config.addPreset(new KloberConfig.UserPreset("Mine", "all", selections, "tokyo_ghoul"));
		config.setEditor(config.editor().withZoom(12).withMirror(true, false).withSize(32, 32)
				.withRecentColour(0xFF112233));

		KloberConfig back = KloberConfig.fromJson(JsonCopy.copy(config.toJson()));
		assertEquals(config.selections(), back.selections());
		assertEquals(config.activePreset(), back.activePreset());
		assertEquals(config.isGlobalEnabled(), back.isGlobalEnabled());
		assertEquals(config.baselineResourcePacks(), back.baselineResourcePacks());
		assertEquals(config.presets().keySet(), back.presets().keySet());
		assertEquals(config.editor(), back.editor());
		assertFalse(back.isCategoryEnabled(TextureCategory.TOOLS));
		assertTrue(back.isCategoryEnabled(TextureCategory.ARMOUR));
	}

	@Test
	void textRoundTripIsStable() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.stack("minecraft:a.png").key(), true);
		String text = config.toJsonString();
		KloberConfig back = KloberConfig.fromJson(com.kloberpacks.util.Json.parseObject(text));
		assertEquals(text, back.toJsonString());
	}

	@Test
	void corruptJsonFallsBackWithoutThrowing() {
		Map<String, Object> broken = new LinkedHashMap<>();
		broken.put("version", "not a number");
		broken.put("selections", "also not a map");
		KloberConfig config = KloberConfig.fromJson(broken);
		assertNotNull(config);
		assertTrue(config.isGlobalEnabled(), "a broken document must not silently disable the mod");
	}

	@Test
	void categoryDerivationHandlesEveryPrefix() {
		assertEquals(TextureCategory.ARMOUR, KloberConfig.categoryOf("armour.helmet"));
		assertEquals(TextureCategory.BLOCKS, KloberConfig.categoryOf("blocks.deepslate"));
		assertEquals(TextureCategory.ITEMS, KloberConfig.categoryOf("items.apple"));
		assertNull(KloberConfig.categoryOf("nonsense"));
		assertNull(KloberConfig.categoryOf(null));
		// An unknown prefix is not a category, so the target stays inactive until it is selected.
		assertFalse(KloberConfig.createDefault().isTargetActive("nonsense.thing"));
	}

	/** Deep copy through the JSON layer, so the round trip cannot pass by sharing mutable maps. */
	private static final class JsonCopy {
		static Map<String, Object> copy(Map<String, Object> source) {
			return com.kloberpacks.util.Json.parseObject(com.kloberpacks.util.Json.write(source));
		}
	}
}
