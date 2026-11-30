package com.kloberpacks.editor;

import com.kloberpacks.util.ColourUtil;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The colour inputs are the editor's most typed-at surface, and a sentinel collision here once rejected
 * every valid hex value, so the boundary colours are pinned.
 */
class ColourManagerTest {
	@Test
	void defaultsAreVisiblePurple() {
		ColourManager colours = new ColourManager();
		assertEquals(0xFF8B5CF6, colours.argb());
		assertEquals(255, colours.alpha());
		assertTrue(colours.inputValid());
		assertEquals("#8B5CF6", colours.hexBuffer());
	}

	@Test
	void hexAcceptsEveryLengthAndCase() {
		ColourManager colours = new ColourManager();
		assertTrue(colours.applyHex("#FFFFFF"));
		assertEquals(0xFFFFFFFF, colours.argb(), "opaque white is a colour, not a failure marker");
		assertTrue(colours.applyHex("#000"));
		assertEquals(0xFF000000, colours.argb());
		assertTrue(colours.applyHex("8b5cf6"));
		assertEquals(0xFF8B5CF6, colours.argb());
		assertTrue(colours.applyHex("#80FF0000"));
		assertEquals(0x80FF0000, colours.argb());
		assertEquals(128, colours.alpha());
	}

	@Test
	void badHexMarksInvalidAndKeepsTheColour() {
		ColourManager colours = new ColourManager();
		colours.applyHex("#FF0000");
		assertFalse(colours.applyHex("#GGHHII"));
		assertFalse(colours.inputValid());
		assertEquals(0xFFFF0000, colours.argb(), "an invalid edit must not change the active colour");
		assertEquals("#GGHHII", colours.hexBuffer(), "the bad text stays so the player can fix it");

		assertFalse(colours.applyHex(""));
		assertFalse(colours.applyHex("#1234"));
		assertFalse(colours.applyHex(null));
		assertTrue(colours.applyHex("#123456"));
		assertTrue(colours.inputValid());
	}

	@Test
	void rgbInputsAreRangeChecked() {
		ColourManager colours = new ColourManager();
		assertTrue(colours.applyRgb("10", "20", "30"));
		assertEquals(0xFF0A141E, colours.argb());
		assertFalse(colours.applyRgb("300", "0", "0"));
		assertFalse(colours.inputValid());
		assertFalse(colours.applyRgb("abc", "0", "0"));
		assertTrue(colours.applyRgb("255", "255", "255"));
		assertEquals(0xFFFFFFFF, colours.argb());
	}

	@Test
	void alphaIsIndependentOfTheBaseColour() {
		ColourManager colours = new ColourManager();
		colours.applyHex("#FF0000");
		colours.setAlpha(64);
		assertEquals(0x40FF0000, colours.argb());
		assertEquals(0x00FF0000, colours.baseRgb(), "the picker keeps the hue when alpha changes");
		colours.setAlpha(900);
		assertEquals(255, colours.alpha(), "values are clamped, not wrapped");
		colours.setAlpha(-5);
		assertEquals(0, colours.alpha());
	}

	@Test
	void setColorFollowsTheHexBuffer() {
		ColourManager colours = new ColourManager();
		colours.setColor(0xFF112233);
		assertEquals(0xFF112233, colours.argb());
		assertEquals("#112233", colours.hexBuffer());
		assertEquals("17", colours.redBuffer());
		assertEquals("34", colours.greenBuffer());
		assertEquals("51", colours.blueBuffer());
	}

	@Test
	void recentColoursAreCappedAndDeduplicated() {
		ColourManager colours = new ColourManager();
		for (int i = 0; i < 40; i++) {
			colours.pushRecent(ColourUtil.rgb(i, i, i));
		}
		assertTrue(colours.recent().size() <= 12, "size was " + colours.recent().size());
		assertEquals(0xFF272727, colours.recent().get(0), "most recent first, stored opaque");

		int before = colours.recent().size();
		colours.pushRecent(colours.recent().get(0));
		assertEquals(before, colours.recent().size(), "duplicates move to the front instead of growing");
		assertEquals(0xFF272727, colours.recent().get(0));

		colours.pushRecent(0);
		assertEquals(before, colours.recent().size(), "transparent is not a colour worth remembering");
	}

	@Test
	void recentListCanBeClearedAndRestored() {
		ColourManager colours = new ColourManager();
		colours.pushRecent(0xFF010203);
		colours.pushRecent(0xFF040506);
		var snapshot = new java.util.ArrayList<>(colours.recent());
		colours.restoreRecent(List.of());
		assertTrue(colours.recent().isEmpty());
		colours.restoreRecent(snapshot);
		assertEquals(snapshot, colours.recent());
		colours.restoreRecent(null);
		assertTrue(colours.recent().isEmpty());
	}

	@Test
	void restoreColourUsesTheColoursOwnAlpha() {
		ColourManager colours = new ColourManager();
		colours.setAlpha(120);
		colours.restoreColour(0xFFABCDEF);
		assertEquals(0xFFABCDEF, colours.argb());
		colours.restoreColour(0x40112233);
		assertEquals(0x40112233, colours.argb(), "a stored alpha is honoured on restore");
		colours.setColor(0);
		assertEquals(0, colours.alpha(), "picking transparency arms a transparent pen");
	}
}
