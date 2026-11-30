package com.kloberpacks.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Colour maths feeds the picker and the readable-text rules; rounding errors are visible to players. */
class ColourUtilTest {
	@Test
	void hexParsingAcceptsWhatPlayersType() {
		assertEquals(0xFF8B5CF6, ColourUtil.parseHex("#8B5CF6"));
		assertEquals(0xFF8B5CF6, ColourUtil.parseHex("8B5CF6"));
		assertEquals(0xFF8B5CF6, ColourUtil.parseHex("  #8b5cf6  "));
		assertEquals(0xFF00FF00, ColourUtil.parseHex("#0F0"));
		assertEquals(0x80FF0000, ColourUtil.parseHex("#80FF0000"));
	}

	@Test
	void badHexFallsBackInsteadOfThrowing() {
		// -1 is the documented failure marker; a valid colour always has the alpha byte set.
		assertEquals(-1, ColourUtil.parseHex(""));
		assertEquals(-1, ColourUtil.parseHex(null));
		assertEquals(-1, ColourUtil.parseHex("purple"));
		assertEquals(-1, ColourUtil.parseHex("#12345"));
		assertFalse(ColourUtil.isHex("zzz"));
		assertFalse(ColourUtil.isHex(""));
		assertTrue(ColourUtil.isHex("#a1B2C3"));
	}

	@Test
	void hexFormattingIsStable() {
		assertEquals("#8B5CF6", ColourUtil.toHex(0xFF8B5CF6));
		assertEquals("#8B5CF6", ColourUtil.toHex(0x128B5CF6));
		assertEquals("#FF8B5CF6", ColourUtil.toHexWithAlpha(0xFF8B5CF6));
	}

	@Test
	void tryParseHexDistinguishesFailureFromDarkColours() {
		// A valid colour is normally a negative int, so "negative means failure" would reject #FFFFFF.
		assertEquals(0xFFFFFFFF, (int) ColourUtil.tryParseHex("#FFFFFF"));
		assertEquals(0xFF000000, (int) ColourUtil.tryParseHex("#000000"));
		assertEquals(0x01020304, (int) ColourUtil.tryParseHex("#01020304"));
		assertEquals(0xFF000000, (int) ColourUtil.tryParseHex("#000"));
		org.junit.jupiter.api.Assertions.assertNull(ColourUtil.tryParseHex(null));
		org.junit.jupiter.api.Assertions.assertNull(ColourUtil.tryParseHex(""));
		org.junit.jupiter.api.Assertions.assertNull(ColourUtil.tryParseHex("#12345"));
		org.junit.jupiter.api.Assertions.assertNull(ColourUtil.tryParseHex("zzz"));
		assertTrue(ColourUtil.isHex("#FFFFFF"));
		assertTrue(ColourUtil.isHex("#a1B2C3"));
		assertFalse(ColourUtil.isHex("#1234"));
		assertFalse(ColourUtil.isHex(null));
	}

	@Test
	void channelsAndAlpha() {
		assertEquals(255, ColourUtil.alpha(0xFF8B5CF6));
		assertEquals(139, ColourUtil.red(0xFF8B5CF6));
		assertEquals(92, ColourUtil.green(0xFF8B5CF6));
		assertEquals(246, ColourUtil.blue(0xFF8B5CF6));
		assertEquals(0x208B5CF6, ColourUtil.withAlpha(0xFF8B5CF6, 32));
		assertEquals(0x800A141E, ColourUtil.argb(128, 10, 20, 30));
	}

	@Test
	void hsvRoundTripsWithinRoundingError() {
		int[] samples = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFF8B5CF6, 0xFFFFFFFF, 0xFF808080, 0xFF123456};
		for (int colour : samples) {
			float[] hsv = ColourUtil.toHsv(colour);
			int back = ColourUtil.fromHsv(hsv[0], hsv[1], hsv[2]);
			assertTrue(Math.abs(ColourUtil.red(back) - ColourUtil.red(colour)) <= 1, "red " + colour);
			assertTrue(Math.abs(ColourUtil.green(back) - ColourUtil.green(colour)) <= 1, "green " + colour);
			assertTrue(Math.abs(ColourUtil.blue(back) - ColourUtil.blue(colour)) <= 1, "blue " + colour);
		}
	}

	@Test
	void blendingIsMonotonicAndEndToEnd() {
		assertEquals(0xFF000000, ColourUtil.blend(0xFF000000, 0xFFFFFFFF, 0.0f));
		assertEquals(0xFFFFFFFF, ColourUtil.blend(0xFF000000, 0xFFFFFFFF, 1.0f));
		int middle = ColourUtil.blend(0xFF000000, 0xFFFFFFFF, 0.5f);
		assertTrue(ColourUtil.red(middle) > 100 && ColourUtil.red(middle) < 160, String.valueOf(middle));
	}

	@Test
	void readableTextPicksContrast() {
		assertTrue(ColourUtil.luminance(ColourUtil.readableText(0xFFFFFFFF)) < 0.2f,
				"dark text on a light background");
		assertTrue(ColourUtil.luminance(ColourUtil.readableText(0xFF101018)) > 0.7f,
				"light text on a dark background");
		assertTrue(ColourUtil.luminance(0xFFFFFFFF) > ColourUtil.luminance(0xFF000000));
	}

	@Test
	void clampingKeepsChannelsLegal() {
		assertEquals(255, ColourUtil.clamp(900));
		assertEquals(0, ColourUtil.clamp(-40));
		assertEquals(12, ColourUtil.clamp(12));
		assertEquals(255, ColourUtil.red(ColourUtil.scale(0xFFFFFFFF, 2.0f)));
	}
}
