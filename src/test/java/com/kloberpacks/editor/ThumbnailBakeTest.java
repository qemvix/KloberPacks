package com.kloberpacks.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Thumbnails are the only way a player recognises a texture in a grid of hundreds, and the first build
 * blitted whole 64x32 equipment sheets into 38 pixel cards, which read as static. These tests pin the
 * crop, the aspect handling and the two resampling modes.
 */
class ThumbnailBakeTest {
	private static final int RED = 0xFFFF0000;
	private static final int GREEN = 0xFF00FF00;
	private static final int BLUE = 0xFF0000FF;

	private static int[] solid(int width, int height, int argb) {
		int[] pixels = new int[width * height];
		java.util.Arrays.fill(pixels, argb);
		return pixels;
	}

	@Test
	void fitIntoKeepsAspectRatioInsideTheBox() {
		int[] wide = ThumbnailBake.fitInto(64, 32, 38, 38);
		assertEquals(38, wide[0]);
		assertEquals(19, wide[1], "a 2:1 sheet fits as 38x19");

		int[] tall = ThumbnailBake.fitInto(32, 64, 40, 40);
		assertEquals(20, tall[0]);
		assertEquals(40, tall[1]);

		int[] square = ThumbnailBake.fitInto(16, 16, 32, 32);
		assertEquals(32, square[0]);
		assertEquals(32, square[1]);

		int[] tiny = ThumbnailBake.fitInto(4, 4, 32, 32);
		assertEquals(32, tiny[0], "small sources are enlarged to fill the box, not left at 4px");

		int[] zero = ThumbnailBake.fitInto(0, 0, 10, 10);
		assertTrue(zero[0] >= 1 && zero[1] >= 1, "never returns an empty size");
	}

	@Test
	void upscaleIsBlockNearestSoPixelArtStaysCrisp() {
		int[] source = new int[]{RED, GREEN, BLUE, 0x00000000};
		int[] out = ThumbnailBake.bake(source, 2, 2, ThumbnailBake.Region.of(2, 2), 4, 4);
		// Each source pixel becomes an exact 2x2 block: no blending, no half pixels.
		assertEquals(RED, out[0]);
		assertEquals(RED, out[1]);
		assertEquals(GREEN, out[2]);
		assertEquals(GREEN, out[3]);
		assertEquals(BLUE, out[8]);
		assertEquals(0, out[15], "the transparent source pixel stays transparent");
		int distinct = 0;
		for (int pixel : out) {
			if (pixel == RED || pixel == GREEN || pixel == BLUE || pixel == 0) {
				distinct++;
			}
		}
		assertEquals(16, distinct, "nearest never invents intermediate colours");
	}

	@Test
	void downscaleAveragesInsteadOfDroppingPixels() {
		// Half red, half green: nearest would show only one of them.
		int[] source = solid(2, 1, RED);
		source[1] = GREEN;
		int[] out = ThumbnailBake.bake(source, 2, 1, ThumbnailBake.Region.of(2, 1), 1, 1);
		assertEquals(1, out.length);
		int red = (out[0] >> 16) & 0xFF;
		int green = (out[0] >> 8) & 0xFF;
		assertTrue(red > 0x40 && green > 0x40, "both colours survive: " + Integer.toHexString(out[0]));
		assertEquals(255, (out[0] >>> 24) & 0xFF, "opaque stays opaque");
	}

	@Test
	void transparentPixelsDoNotDarkenTheAverage() {
		// One opaque red pixel next to one fully transparent pixel. A naive channel average drags the
		// result toward black; premultiplication must keep the hue and report coverage as alpha.
		int[] source = new int[]{RED, 0x00FF0000};
		int[] out = ThumbnailBake.bake(source, 2, 1, ThumbnailBake.Region.of(2, 1), 1, 1);
		assertEquals(0xFF0000, out[0] & 0xFFFFFF, "the colour of a partly transparent region is still red");
		assertEquals(127, (out[0] >>> 24) & 0xFF, "and its alpha is the coverage of the box");
	}

	@Test
	void fullyTransparentRegionStaysTransparent() {
		int[] out = ThumbnailBake.bake(solid(4, 4, 0x00FFFFFF), 4, 4, ThumbnailBake.Region.of(4, 4), 2, 2);
		for (int pixel : out) {
			assertEquals(0, pixel);
		}
	}

	@Test
	void croppingShowsOnlyTheRequestedRegion() {
		int[] source = new int[4 * 4];
		for (int y = 0; y < 4; y++) {
			for (int x = 0; x < 4; x++) {
				source[y * 4 + x] = y < 2 ? RED : BLUE;
			}
		}
		int[] top = ThumbnailBake.bake(source, 4, 4, new ThumbnailBake.Region(0, 0, 4, 2), 4, 1);
		for (int pixel : top) {
			assertEquals(RED, pixel, "the top half is all red");
		}
		int[] bottom = ThumbnailBake.bake(source, 4, 4, new ThumbnailBake.Region(0, 2, 4, 4), 4, 1);
		for (int pixel : bottom) {
			assertEquals(BLUE, pixel, "the bottom half is all blue");
		}
	}

	@Test
	void degenerateRegionsAndSizesDoNotThrow() {
		int[] source = solid(4, 4, RED);
		// An empty region clamps to one source pixel and is still drawn at the requested size.
		assertEquals(4, ThumbnailBake.bake(source, 4, 4, new ThumbnailBake.Region(3, 3, 3, 3), 2, 2).length);
		assertEquals(4, ThumbnailBake.bake(source, 4, 4, new ThumbnailBake.Region(-4, -4, 100, 100), 2, 2).length);
		assertEquals(1, ThumbnailBake.bake(source, 4, 4, ThumbnailBake.Region.of(4, 4), 0, 0).length);
		assertEquals(9, ThumbnailBake.bake(null, 4, 4, ThumbnailBake.Region.of(4, 4), 3, 3).length);
		assertEquals(9, ThumbnailBake.bake(new int[0], 0, 0, ThumbnailBake.Region.of(4, 4), 3, 3).length);
		for (int pixel : ThumbnailBake.bake(null, 4, 4, ThumbnailBake.Region.of(4, 4), 3, 3)) {
			assertEquals(0, pixel, "a missing source is a transparent preview, not garbage");
		}
	}

	@Test
	void regionHelpersReportTheirOwnSize() {
		assertEquals(32, ThumbnailBake.Region.of(32, 16).width());
		assertEquals(16, ThumbnailBake.Region.of(32, 16).height());
		assertEquals(1, new ThumbnailBake.Region(4, 4, 4, 4).width(), "an empty region clamps to one pixel");
	}

	@Test
	void outputIsAlwaysTheRequestedSize() {
		int[] out = ThumbnailBake.bake(solid(64, 32, RED), 64, 32, ThumbnailBake.Region.of(64, 32), 38, 19);
		assertEquals(38 * 19, out.length);
		out = ThumbnailBake.bake(solid(16, 16, RED), 16, 16, ThumbnailBake.Region.of(16, 16), 38, 38);
		assertEquals(38 * 38, out.length);
	}
}
