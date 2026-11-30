package com.kloberpacks.texture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TextureRef is the only thing stored in the config, so its serialisation must be lossless. */
class TextureRefTest {
	@Test
	void everyKindRoundTrips() {
		assertRoundTrip(TextureRef.stack("minecraft:textures/item/iron_sword.png"));
		assertRoundTrip(TextureRef.pack("barebones_pvp", "minecraft:textures/item/iron_sword.png"));
		assertRoundTrip(TextureRef.preset("tokyo_ghoul", "minecraft:textures/entity/equipment/humanoid/netherite.png"));
		assertRoundTrip(TextureRef.custom("kloberpacks:custom/my-helmet.png"));
	}

	private static void assertRoundTrip(TextureRef ref) {
		String key = ref.key();
		TextureRef back = TextureRef.parse(key);
		assertEquals(ref, back, "key " + key + " did not round trip");
		assertEquals(key, back.key());
	}

	@Test
	void noneIsStableAndParsesBack() {
		assertEquals("none", TextureRef.none().key());
		assertTrue(TextureRef.none().isNone());
		assertTrue(TextureRef.parse("none").isNone());
		assertTrue(TextureRef.parse(null).isNone());
		assertTrue(TextureRef.parse("   ").isNone());
		assertTrue(TextureRef.parse("garbage").isNone());
	}

	@Test
	void hashesSeparatePresetSourcesFromPaths() {
		// Preset ids and identifiers both contain ':', so '#' must keep them apart.
		TextureRef ref = TextureRef.preset("pack:id", "minecraft:textures/a.png");
		assertEquals("preset:pack:id#minecraft:textures/a.png", ref.key());
		TextureRef back = TextureRef.parse(ref.key());
		assertEquals("pack:id", back.source());
		assertEquals("minecraft:textures/a.png", back.path());
	}

	@Test
	void unknownPrefixDegradesToNone() {
		assertTrue(TextureRef.parse("bogus:some/path.png").isNone());
	}

	@Test
	void fileNameIsLastPathComponent() {
		assertEquals("diamond.png", TextureRef.stack("minecraft:textures/item/diamond.png").fileName());
		assertEquals("", TextureRef.none().fileName());
	}

	@Test
	void customKindIsRecognised() {
		assertTrue(TextureRef.custom("kloberpacks:custom/x.png").isCustom());
		assertTrue(TextureRef.custom("kloberpacks:custom/x.png").kind() == TextureRef.Kind.CUSTOM);
	}

	@Test
	void kindsResolveFromPrefix() {
		for (TextureRef.Kind kind : TextureRef.Kind.values()) {
			assertNotNull(TextureRef.Kind.fromPrefix(kind.prefix()));
			assertEquals(kind, TextureRef.Kind.fromPrefix(kind.prefix()));
		}
		assertEquals(null, TextureRef.Kind.fromPrefix("nope"));
	}

	@Test
	void targetIdsMatchCategories() {
		for (ArmourSlot slot : ArmourSlot.values()) {
			String id = ArmourSlot.targetId(slot);
			assertTrue(id.startsWith("armour."), id);
			assertEquals(slot, ArmourSlot.byId(id.substring(id.indexOf('.') + 1)));
			assertEquals(TextureCategory.ARMOUR, KloberConfigCategoryProbe.categoryOf(id));
		}
	}

	/** Small indirection keeps the category-derivation rule under test without importing config. */
	private static final class KloberConfigCategoryProbe {
		static com.kloberpacks.texture.TextureCategory categoryOf(String targetId) {
			int dot = targetId.indexOf('.');
			String prefix = dot < 0 ? targetId : targetId.substring(0, dot);
			TextureCategory category = TextureCategory.byId(prefix);
			return category == null ? TextureCategory.MISC : category;
		}
	}
}
