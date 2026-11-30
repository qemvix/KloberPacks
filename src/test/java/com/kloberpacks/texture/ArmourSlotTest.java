package com.kloberpacks.texture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Armour cropping is the trickiest arithmetic in the mod: a shared 64x32 humanoid sheet holds helmet,
 * chestplate and boots in fixed regions, and community sheets are frequently 2x or 4x upscales.
 */
class ArmourSlotTest {
	@Test
	void vanillaSheetRectanglesMatchTheModel() {
		assertRect(ArmourSlot.HELMET, 64, 32, 0, 0, 32, 16);
		assertRect(ArmourSlot.CHESTPLATE, 64, 32, 16, 16, 56, 32);
		assertRect(ArmourSlot.BOOTS, 64, 32, 0, 16, 16, 32);
		assertRect(ArmourSlot.LEGGINGS, 64, 32, 0, 0, 64, 32);
	}

	private static void assertRect(ArmourSlot slot, int sheetWidth, int sheetHeight, int x0, int y0, int x1,
			int y1) {
		ArmourSlot.Rect rect = slot.pixelRect(sheetWidth, sheetHeight);
		assertEquals(x0, rect.x0(), slot + " x0");
		assertEquals(y0, rect.y0(), slot + " y0");
		assertEquals(x1, rect.x1(), slot + " x1");
		assertEquals(y1, rect.y1(), slot + " y1");
		assertEquals(x1 - x0, rect.width());
		assertEquals(y1 - y0, rect.height());
	}

	@Test
	void upscaledSheetsScaleProportionally() {
		assertRect(ArmourSlot.HELMET, 128, 64, 0, 0, 64, 32);
		assertRect(ArmourSlot.HELMET, 256, 128, 0, 0, 128, 64);
		assertRect(ArmourSlot.CHESTPLATE, 128, 64, 32, 32, 112, 64);
		assertRect(ArmourSlot.BOOTS, 256, 128, 0, 64, 64, 128);
	}

	@Test
	void leggingsUseTheirOwnLayerGroup() {
		assertSame(ArmourSlot.LayerType.HUMANOID_LEGGINGS, ArmourSlot.LEGGINGS.layerType());
		assertSame(ArmourSlot.LayerType.HUMANOID, ArmourSlot.HELMET.layerType());
		assertSame(ArmourSlot.LayerType.HUMANOID, ArmourSlot.CHESTPLATE.layerType());
		assertSame(ArmourSlot.LayerType.HUMANOID, ArmourSlot.BOOTS.layerType());
		assertEquals("humanoid", ArmourSlot.LayerType.HUMANOID.folder());
		assertEquals("humanoid_leggings", ArmourSlot.LayerType.HUMANOID_LEGGINGS.folder());
	}

	@Test
	void slotsResolveByIdOnly() {
		assertSame(ArmourSlot.CHESTPLATE, ArmourSlot.byId("chestplate"));
		assertNull(ArmourSlot.byId("shield"));
		assertNull(ArmourSlot.byId(null));
		assertNull(ArmourSlot.byId(""));
	}

	@Test
	void everySlotHasUiText() {
		for (ArmourSlot slot : ArmourSlot.values()) {
			assertTrue(slot.displayName().length() > 1);
			assertTrue(slot.translationKey().startsWith("kloberpacks.armour."));
			assertTrue(slot.id().equals(slot.id().toLowerCase(java.util.Locale.ROOT)));
		}
	}

	@Test
	void targetIdsAreNamespacedByCategory() {
		assertEquals("armour.helmet", ArmourSlot.targetId(ArmourSlot.HELMET));
		assertEquals("armour.boots", ArmourSlot.targetId(ArmourSlot.BOOTS));
	}
}
