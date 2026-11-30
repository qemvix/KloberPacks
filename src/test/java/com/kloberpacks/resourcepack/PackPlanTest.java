package com.kloberpacks.resourcepack;

import com.kloberpacks.config.KloberConfig;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TargetDefinition;
import com.kloberpacks.texture.TextureCategory;
import com.kloberpacks.texture.TextureRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plan is the contract between "what the player chose" and "what lands on disk", so the interesting
 * cases (per-piece armour composition, disabled rows, self-referential overrides) are pinned here.
 */
class PackPlanTest {
	private static final List<PackPlan.ArmourSheet> SHEETS = sheets("diamond", "netherite", "leather");

	private static List<PackPlan.ArmourSheet> sheets(String... materials) {
		List<PackPlan.ArmourSheet> out = new ArrayList<>();
		for (String material : materials) {
			for (ArmourSlot.LayerType type : ArmourSlot.LayerType.values()) {
				out.add(new PackPlan.ArmourSheet(material, type,
						TextureRef.stack(ResourcePackLayout.equipmentSheetIdentifier(material, type))));
			}
		}
		return out;
	}

	private static List<PackEntry.SheetComposite> composites(PackPlan.Result plan) {
		return plan.entries().stream().filter(PackEntry.SheetComposite.class::isInstance)
				.map(PackEntry.SheetComposite.class::cast).toList();
	}

	@Test
	void emptyConfigProducesAnEmptyPlan() {
		KloberConfig config = KloberConfig.createDefault();
		PackPlan.Result plan = PackPlan.build(config, Map.of(), SHEETS);
		assertTrue(plan.isEmpty());
		assertTrue(plan.entries().isEmpty());
		assertTrue(plan.warnings().isEmpty());
	}

	@Test
	void globallyDisabledConfigProducesNoFiles() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("armour.helmet", TextureRef.preset("p", "minecraft:a.png").key(), true);
		config.setGlobalEnabled(false);
		assertTrue(PackPlan.build(config, Map.of(), SHEETS).isEmpty());
	}

	@Test
	void armourSelectionRebuildsOneSheetPerMaterialAndLayerGroup() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection(ArmourSlot.targetId(ArmourSlot.HELMET),
				TextureRef.preset("tokyo_ghoul", "minecraft:textures/entity/equipment/humanoid/netherite.png").key(),
				true);
		PackPlan.Result plan = PackPlan.build(config, armourTargets(), SHEETS);

		List<PackEntry.SheetComposite> sheets = composites(plan);
		assertEquals(3, sheets.size(), "one humanoid sheet per material, leggings untouched");
		for (PackEntry.SheetComposite sheet : sheets) {
			assertEquals(1, sheet.layers().size());
			assertEquals(ArmourSlot.HELMET, sheet.layers().get(0).slot());
			assertTrue(sheet.archivePath().startsWith("assets/minecraft/textures/entity/equipment/humanoid/"),
					sheet.archivePath());
			assertTrue(sheet.archivePath().endsWith(".png"), sheet.archivePath());
			// The composite starts from the sheet vanilla (or the enabled pack) already uses.
			assertTrue(sheet.base().key().startsWith("stack:minecraft:textures/entity/equipment/"),
					sheet.base().key());
		}
		assertTrue(plan.entries().stream().noneMatch(entry -> entry.archivePath().endsWith(".json")),
				"no equipment JSON is rewritten, so an enabled pack keeps its own armour definitions");
	}

	@Test
	void eachArmourSlotContributesToItsOwnLayerGroup() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection(ArmourSlot.targetId(ArmourSlot.HELMET), TextureRef.stack("minecraft:h.png").key(), true);
		config.setSelection(ArmourSlot.targetId(ArmourSlot.CHESTPLATE),
				TextureRef.stack("minecraft:c.png").key(), true);
		config.setSelection(ArmourSlot.targetId(ArmourSlot.LEGGINGS),
				TextureRef.stack("minecraft:l.png").key(), true);
		config.setSelection(ArmourSlot.targetId(ArmourSlot.BOOTS), TextureRef.stack("minecraft:b.png").key(), true);
		config.setSelectionEnabled(ArmourSlot.targetId(ArmourSlot.BOOTS), false);

		PackPlan.Result plan = PackPlan.build(config, armourTargets(), SHEETS);
		List<PackEntry.SheetComposite> sheets = composites(plan);
		assertEquals(6, sheets.size(), "three materials, body and leggings groups");
		for (PackEntry.SheetComposite sheet : sheets) {
			boolean leggings = sheet.archivePath().contains("humanoid_leggings");
			List<String> slots = sheet.layers().stream().map(layer -> layer.slot().id()).sorted().toList();
			if (leggings) {
				assertEquals(List.of("leggings"), slots);
			} else {
				assertEquals(List.of("chestplate", "helmet"), slots);
			}
		}
		assertTrue(plan.entries().stream()
				.flatMap(sheet -> ((PackEntry.SheetComposite) sheet).layers().stream())
				.noneMatch(layer -> layer.slot() == ArmourSlot.BOOTS), "a disabled row writes nothing");
	}

	@Test
	void armourWithoutSheetsWarnsInsteadOfFailing() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection(ArmourSlot.targetId(ArmourSlot.HELMET),
				TextureRef.preset("p", "minecraft:x.png").key(), true);
		PackPlan.Result plan = PackPlan.build(config, armourTargets(), List.of());
		assertTrue(plan.entries().isEmpty(), "nothing to crop into");
		assertFalse(plan.warnings().isEmpty());
	}

	@Test
	void genericTargetsCopyTheirTexture() {
		KloberConfig config = KloberConfig.createDefault();
		String targetId = "items.minecraft:textures/item/bow.png";
		config.setSelection(targetId, TextureRef.pack("barebones", "minecraft:textures/item/bow.png").key(), true);
		TargetDefinition target = new TargetDefinition(targetId, TextureCategory.ITEMS, "Bow", "",
				List.of("minecraft:textures/item/bow.png"), "bow");
		PackPlan.Result plan = PackPlan.build(config, Map.of(targetId, target), SHEETS);

		assertEquals(1, plan.entries().size());
		PackEntry.CopyTexture copy = (PackEntry.CopyTexture) plan.entries().get(0);
		assertEquals("assets/minecraft/textures/item/bow.png", copy.archivePath());
		assertTrue(copy.withMetadata(), "pack textures keep their .mcmeta when they have one");
	}

	@Test
	void customTexturesAreCopiedWithoutMetadataAssumptions() {
		KloberConfig config = KloberConfig.createDefault();
		String targetId = "items.minecraft:textures/item/bow.png";
		config.setSelection(targetId, TextureRef.custom("kloberpacks:custom/my_bow.png").key(), true);
		TargetDefinition target = new TargetDefinition(targetId, TextureCategory.ITEMS, "Bow", "",
				List.of("minecraft:textures/item/bow.png"), "bow");
		PackPlan.Result plan = PackPlan.build(config, Map.of(targetId, target), SHEETS);
		PackEntry.CopyTexture copy = (PackEntry.CopyTexture) plan.entries().get(0);
		assertFalse(copy.withMetadata());
	}

	@Test
	void selectingTheSameStackPathIsANoOp() {
		KloberConfig config = KloberConfig.createDefault();
		String targetId = "items.minecraft:textures/item/bow.png";
		config.setSelection(targetId, TextureRef.stack("minecraft:textures/item/bow.png").key(), true);
		TargetDefinition target = new TargetDefinition(targetId, TextureCategory.ITEMS, "Bow", "",
				List.of("minecraft:textures/item/bow.png"), "bow");
		PackPlan.Result plan = PackPlan.build(config, Map.of(targetId, target), SHEETS);
		assertTrue(plan.entries().isEmpty(), "freezing vanilla onto itself writes nothing");
		assertFalse(plan.warnings().isEmpty());
	}

	@Test
	void unknownTargetIdFallsBackToTheIdItself() {
		KloberConfig config = KloberConfig.createDefault();
		String targetId = "items.minecraft:textures/item/crossbow.png";
		config.setSelection(targetId, TextureRef.preset("p", "minecraft:a.png").key(), true);
		PackPlan.Result plan = PackPlan.build(config, Map.of(), SHEETS);
		assertEquals(1, plan.entries().size());
		assertEquals("assets/minecraft/textures/item/crossbow.png",
				((PackEntry.CopyTexture) plan.entries().get(0)).archivePath());
	}

	@Test
	void invalidIdentifiersAreSkippedWithAWarning() {
		KloberConfig config = KloberConfig.createDefault();
		config.setSelection("items.bad", TextureRef.preset("p", "minecraft:a.png").key(), true);
		TargetDefinition target = new TargetDefinition("items.bad", TextureCategory.ITEMS, "Bad", "",
				List.of("MISTAKEN Capital"), "x");
		PackPlan.Result plan = PackPlan.build(config, Map.of("items.bad", target), SHEETS);
		assertTrue(plan.entries().isEmpty());
		assertTrue(plan.warnings().stream().anyMatch(warning -> warning.contains("invalid resource identifier")),
				plan.warnings().toString());
	}

	@Test
	void pathsNeverCollideAcrossNamespaces() {
		assertEquals("assets/minecraft/textures/item/bow.png",
				ResourcePackLayout.archivePath("minecraft:textures/item/bow.png"));
		assertEquals("assets/kloberpacks/textures/custom/bow.png",
				ResourcePackLayout.customTextureArchivePath("bow"));
		assertEquals("kloberpacks:textures/custom/bow.png", ResourcePackLayout.customTextureId("Bow"));
		assertEquals("minecraft:textures/item/bow.png",
				ResourcePackLayout.identifierFromArchive("assets/minecraft/textures/item/bow.png"));
		assertEquals("minecraft:textures/entity/equipment/humanoid_leggings/diamond.png",
				ResourcePackLayout.equipmentSheetIdentifier("diamond", ArmourSlot.LayerType.HUMANOID_LEGGINGS));
		assertEquals("assets/minecraft/textures/entity/equipment/humanoid/diamond.png",
				ResourcePackLayout.equipmentSheetArchivePath("diamond", ArmourSlot.LayerType.HUMANOID));
	}

	@Test
	void primaryPathFallbackHandlesOddInput() {
		assertEquals("minecraft:textures/item/bow.png",
				PackPlan.primaryPathFromId("items.minecraft:textures/item/bow.png"));
		assertEquals("", PackPlan.primaryPathFromId("noIdentifier"));
		assertEquals("", PackPlan.primaryPathFromId(null));
		assertEquals("", PackPlan.primaryPathFromId("items."));
	}

	private static Map<String, TargetDefinition> armourTargets() {
		Map<String, TargetDefinition> targets = new LinkedHashMap<>();
		for (ArmourSlot slot : ArmourSlot.values()) {
			TargetDefinition definition = TargetDefinition.armour(slot, List.of());
			targets.put(definition.id(), definition);
		}
		return targets;
	}
}
