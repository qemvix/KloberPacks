package com.kloberpacks.resourcepack;

import com.kloberpacks.texture.ArmourSlot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Per-piece armour is only possible because each piece owns a fixed region of the material sheet. If that
 * cropping is wrong the player wears the wrong body part, which is exactly the pink-and-black failure the
 * first build produced, so the region maths and the composite are pinned here.
 */
class ArmourCompositeTest {
	private static final int HELMET = 0xFFFF0000;
	private static final int CHEST = 0xFF00FF00;
	private static final int LEGS = 0xFF0000FF;
	private static final int BASE = 0xFF808080;

	private static int[] sheet(int width, int height, int value) {
		int[] pixels = new int[width * height];
		java.util.Arrays.fill(pixels, value);
		return pixels;
	}

	@Test
	void compositeKeepsTheBaseWhereNothingIsPasted() {
		int[] base = sheet(16, 16, BASE);
		int[] out = ArmourComposite.composite(base, 16, 16, List.of());
		assertEquals(16 * 16, out.length);
		for (int pixel : out) {
			assertEquals(BASE, pixel);
		}
		assertNotEquals(out, base, "the base array is never written to");
	}

	@Test
	void compositeDoesNotMutateTheBase() {
		int[] base = sheet(16, 16, BASE);
		ArmourComposite.composite(base, 16, 16,
				List.of(new ArmourComposite.Layer(ArmourSlot.HELMET, sheet(16, 16, HELMET), 16, 16)));
		for (int pixel : base) {
			assertEquals(BASE, pixel, "the caller keeps its copy of the sheet");
		}
	}

	@Test
	void helmetOnlyChangesTheHelmetRegion() {
		int[] base = sheet(32, 32, BASE);
		int[] out = ArmourComposite.composite(base, 32, 32,
				List.of(new ArmourComposite.Layer(ArmourSlot.HELMET, sheet(32, 32, HELMET), 32, 32)));

		ArmourSlot.Rect helmet = ArmourSlot.HELMET.pixelRect(32, 32);
		ArmourSlot.Rect chest = ArmourSlot.CHESTPLATE.pixelRect(32, 32);
		for (int y = helmet.y0(); y < helmet.y1(); y++) {
			for (int x = helmet.x0(); x < helmet.x1(); x++) {
				assertEquals(HELMET, out[y * 32 + x], "inside the helmet region at " + x + "," + y);
			}
		}
		for (int y = chest.y0(); y < chest.y1(); y++) {
			for (int x = chest.x0(); x < chest.x1(); x++) {
				assertEquals(BASE, out[y * 32 + x], "the chestplate region must stay the base sheet");
			}
		}
	}

	@Test
	void piecesFromDifferentResolutionsLandInTheSameRegion() {
		// Vanilla equipment sheets are 64x32. A 32x16 texture pack's sheet covers the same model space, so
		// its pixels must scale into the 64x32 region without shifting onto another piece. Helmet and
		// chestplate share this sheet; leggings lives in its own folder and is tested separately.
		int[] base = sheet(64, 32, BASE);
		int[] out = ArmourComposite.composite(base, 64, 32, List.of(
				new ArmourComposite.Layer(ArmourSlot.HELMET, sheet(32, 16, HELMET), 32, 16),
				new ArmourComposite.Layer(ArmourSlot.CHESTPLATE, sheet(64, 32, CHEST), 64, 32)));

		ArmourSlot.Rect helmet = ArmourSlot.HELMET.pixelRect(64, 32);
		int painted = 0;
		for (int y = helmet.y0(); y < helmet.y1(); y++) {
			for (int x = helmet.x0(); x < helmet.x1(); x++) {
				if (out[y * 64 + x] == HELMET) {
					painted++;
				}
			}
		}
		assertEquals((helmet.x1() - helmet.x0()) * (helmet.y1() - helmet.y0()), painted,
				"the whole upscaled helmet region is covered");

		ArmourSlot.Rect chest = ArmourSlot.CHESTPLATE.pixelRect(64, 32);
		assertEquals(CHEST, out[chest.y0() * 64 + chest.x0()], "the chestplate pastes at native size");

		ArmourSlot.Rect boots = ArmourSlot.BOOTS.pixelRect(64, 32);
		assertEquals(BASE, out[boots.y0() * 64 + boots.x0()], "an unselected piece keeps the base sheet");
	}

	@Test
	void leggingsSheetIsItsOwnComposite() {
		int[] base = sheet(64, 32, BASE);
		int[] out = ArmourComposite.composite(base, 64, 32,
				List.of(new ArmourComposite.Layer(ArmourSlot.LEGGINGS, sheet(32, 16, LEGS), 32, 16)));
		// The leggings group draws the entire sheet, so the whole 64x32 canvas comes from that one piece.
		int legs = 0;
		for (int pixel : out) {
			if (pixel == LEGS) {
				legs++;
			}
		}
		assertEquals(64 * 32, legs);
	}

	@Test
	void transparentSourcePixelsLeaveTheBaseVisible() {
		int[] base = sheet(16, 16, BASE);
		int[] piece = new int[16 * 16]; // fully transparent
		ArmourSlot.Rect rect = ArmourSlot.CHESTPLATE.pixelRect(16, 16);
		piece[rect.y0() * 16 + rect.x0()] = CHEST; // one opaque pixel only

		int[] out = ArmourComposite.composite(base, 16, 16,
				List.of(new ArmourComposite.Layer(ArmourSlot.CHESTPLATE, piece, 16, 16)));
		assertEquals(CHEST, out[rect.y0() * 16 + rect.x0()]);
		assertEquals(BASE, out[rect.y0() * 16 + rect.x0() + 1], "transparent pixels do not erase the base");
	}

	@Test
	void laterLayersWin() {
		int[] base = sheet(16, 16, BASE);
		int[] out = ArmourComposite.composite(base, 16, 16, List.of(
				new ArmourComposite.Layer(ArmourSlot.HELMET, sheet(16, 16, HELMET), 16, 16),
				new ArmourComposite.Layer(ArmourSlot.HELMET, sheet(16, 16, CHEST), 16, 16)));
		ArmourSlot.Rect rect = ArmourSlot.HELMET.pixelRect(16, 16);
		assertEquals(CHEST, out[rect.y0() * 16 + rect.x0()], "the last paste is on top");
	}

	@Test
	void missingBaseStillProducesAUsableSheet() {
		int[] out = ArmourComposite.composite(null, 16, 16,
				List.of(new ArmourComposite.Layer(ArmourSlot.BOOTS, sheet(16, 16, LEGS), 16, 16)));
		ArmourSlot.Rect boots = ArmourSlot.BOOTS.pixelRect(16, 16);
		assertEquals(LEGS, out[boots.y0() * 16 + boots.x0()]);
		assertEquals(0, out[0], "the rest of the sheet is transparent, not garbage");
	}

	@Test
	void malformedInputsAreIgnoredInsteadOfThrowing() {
		int[] dst = sheet(8, 8, BASE);
		ArmourComposite.copyRegion(dst, 8, 8, null, 8, 8, ArmourSlot.HELMET);
		ArmourComposite.copyRegion(dst, 8, 8, sheet(4, 4, HELMET), 0, 4, ArmourSlot.HELMET);
		ArmourComposite.copyRegion(dst, 8, 8, sheet(4, 4, HELMET), 4, 0, ArmourSlot.HELMET);
		for (int pixel : dst) {
			assertEquals(BASE, pixel, "a malformed source is skipped rather than read out of bounds");
		}
		// The same call with valid sizes does paint, so the guard above is not silently doing nothing.
		ArmourComposite.copyRegion(dst, 8, 8, sheet(8, 4, HELMET), 8, 4, ArmourSlot.HELMET);
		assertNotEquals(BASE, dst[0]);
	}

	@Test
	void everySlotOwnsADistinctRegionOnTheVanillaGrid() {
		ArmourSlot[] slots = ArmourSlot.values();
		for (int i = 0; i < slots.length; i++) {
			for (int j = i + 1; j < slots.length; j++) {
				if (slots[i].layerType() != slots[j].layerType()) {
					continue;
				}
				ArmourSlot.Rect a = slots[i].pixelRect(64, 32);
				ArmourSlot.Rect b = slots[j].pixelRect(64, 32);
				boolean overlaps = a.x0() < b.x1() && b.x0() < a.x1() && a.y0() < b.y1() && b.y0() < a.y1();
				assertTrue(!overlaps, slots[i].id() + " overlaps " + slots[j].id() + " on a 64x32 sheet");
			}
		}
		// 64x32 is vanilla's own grid, so the model-space rects map through unchanged.
		assertEquals(0, ArmourSlot.HELMET.pixelRect(64, 32).x0());
		assertEquals(32, ArmourSlot.HELMET.pixelRect(64, 32).x1());
		assertEquals(16, ArmourSlot.HELMET.pixelRect(64, 32).y1());
		assertEquals(16, ArmourSlot.CHESTPLATE.pixelRect(64, 32).x0());
		assertEquals(56, ArmourSlot.CHESTPLATE.pixelRect(64, 32).x1());
		assertEquals(32, ArmourSlot.CHESTPLATE.pixelRect(64, 32).y1());
		assertEquals(16, ArmourSlot.BOOTS.pixelRect(64, 32).x1());
		assertEquals(64, ArmourSlot.LEGGINGS.pixelRect(64, 32).x1());
	}

	@Test
	void compositeSizeIsAlwaysTheBaseSize() {
		int[] out = ArmourComposite.composite(sheet(64, 32, BASE), 64, 32,
				List.of(new ArmourComposite.Layer(ArmourSlot.HELMET, sheet(128, 64, HELMET), 128, 64)));
		assertEquals(64 * 32, out.length);
		assertEquals(HELMET, out[0], "a 2x sheet maps into the same region");
		assertEquals(BASE, out[31 * 64 + 63], "outside the region nothing changed");
	}
}
