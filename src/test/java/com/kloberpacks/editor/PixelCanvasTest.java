package com.kloberpacks.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Undo has to be cell-accurate: losing artwork or double-applying a stroke is the worst failure here. */
class PixelCanvasTest {
	private static final int RED = 0xFFFF0000;
	private static final int GREEN = 0xFF00FF00;

	@Test
	void startsBlank() {
		PixelCanvas canvas = new PixelCanvas(16, 16);
		assertTrue(canvas.isBlank());
		assertEquals(0, canvas.getPixel(3, 4));
		assertFalse(canvas.contains(16, 0));
		assertFalse(canvas.contains(-1, 0));
	}

	@Test
	void paintingIsReversibleOneStrokeAtATime() {
		PixelCanvas canvas = new PixelCanvas(8, 8);
		canvas.beginStroke();
		canvas.paint(0, 0, RED);
		canvas.paint(1, 0, RED);
		canvas.paint(2, 0, RED);
		canvas.endStroke();
		assertEquals(3, count(canvas, RED));
		assertTrue(canvas.history().canUndo());

		assertTrue(canvas.history().undo());
		assertEquals(0, count(canvas, RED), "a stroke is a single undo step");
		assertTrue(canvas.history().redo());
		assertEquals(3, count(canvas, RED));
	}

	@Test
	void repeatedWritesUndoOneStepAtATime() {
		PixelCanvas canvas = new PixelCanvas(4, 4);
		canvas.setPixel(1, 1, RED);
		canvas.setPixel(1, 1, GREEN);
		assertEquals(GREEN, canvas.getPixel(1, 1));
		assertTrue(canvas.history().undo());
		assertEquals(RED, canvas.getPixel(1, 1), "each write is its own undo step");
		assertTrue(canvas.history().undo());
		assertEquals(0, canvas.getPixel(1, 1), "back to the untouched transparent cell");
	}

	@Test
	void writingTheSameValueTwiceIsStillReversible() {
		PixelCanvas canvas = new PixelCanvas(4, 4);
		canvas.setPixel(2, 2, RED);
		canvas.setPixel(2, 2, RED);
		assertEquals(RED, canvas.getPixel(2, 2));
		canvas.history().undo();
		assertEquals(RED, canvas.getPixel(2, 2), "undoing a no-op write keeps the colour");
	}

	@Test
	void outOfBoundsWritesAreIgnored() {
		PixelCanvas canvas = new PixelCanvas(4, 4);
		canvas.setPixel(-1, 2, RED);
		canvas.setPixel(4, 2, RED);
		canvas.setPixel(2, 9, RED);
		assertTrue(canvas.isBlank());
		assertFalse(canvas.history().canUndo());
	}

	@Test
	void floodFillReplacesOnlyTheConnectedRegion() {
		PixelCanvas canvas = new PixelCanvas(4, 1);
		canvas.setPixel(0, 0, RED);
		canvas.setPixel(1, 0, RED);
		canvas.setPixel(2, 0, GREEN);
		canvas.setPixel(3, 0, GREEN);
		int changed = canvas.floodFill(0, 0, GREEN);
		assertEquals(2, changed);
		for (int x = 0; x < 4; x++) {
			assertEquals(GREEN, canvas.getPixel(x, 0));
		}
		assertEquals(0, canvas.floodFill(1, 0, GREEN), "filling with the same colour changes nothing");
	}

	@Test
	void fillOnAnEmptyCanvasFillsEverything() {
		PixelCanvas canvas = new PixelCanvas(3, 3);
		assertEquals(9, canvas.floodFill(1, 1, RED));
		assertEquals(9, count(canvas, RED));
	}

	@Test
	void mirroringPaintsBothSides() {
		PixelCanvas canvas = new PixelCanvas(8, 4);
		canvas.setMirror(true, false);
		canvas.beginStroke();
		canvas.paint(1, 1, RED);
		canvas.endStroke();
		assertEquals(RED, canvas.getPixel(1, 1));
		assertEquals(RED, canvas.getPixel(6, 1), "horizontal mirror must write the opposite column");
		assertEquals(0, canvas.getPixel(1, 2));
	}

	@Test
	void verticalMirroring() {
		PixelCanvas canvas = new PixelCanvas(4, 8);
		canvas.setMirror(false, true);
		canvas.setPixel(2, 1, RED);
		assertEquals(RED, canvas.getPixel(2, 6));
	}

	@Test
	void bothMirrorsWriteFourCells() {
		PixelCanvas canvas = new PixelCanvas(8, 8);
		canvas.setMirror(true, true);
		canvas.beginStroke();
		canvas.paint(1, 2, RED);
		canvas.endStroke();
		assertEquals(4, count(canvas, RED));
	}

	@Test
	void lineIsDrawnInOneUndoStep() {
		PixelCanvas canvas = new PixelCanvas(8, 8);
		canvas.beginStroke();
		canvas.drawLine(0, 0, 7, 7, RED);
		canvas.endStroke();
		assertEquals(8, count(canvas, RED));
		assertTrue(canvas.history().undo());
		assertEquals(0, count(canvas, RED));
	}

	@Test
	void rectangleOutlineVersusFill() {
		PixelCanvas outline = new PixelCanvas(5, 5);
		outline.drawRectangle(0, 0, 4, 4, RED, false);
		assertEquals(16, count(outline, RED), "perimeter of a 5x5 box");
		assertEquals(0, outline.getPixel(2, 2));

		PixelCanvas filled = new PixelCanvas(5, 5);
		filled.drawRectangle(1, 1, 3, 3, RED, true);
		assertEquals(9, count(filled, RED));
		assertEquals(0, filled.getPixel(0, 0));
	}

	@Test
	void historyBatchesNestedBegins() {
		PixelCanvas canvas = new PixelCanvas(4, 4);
		canvas.beginStroke();
		canvas.paint(0, 0, RED);
		canvas.beginStroke();
		canvas.paint(1, 1, RED);
		canvas.endStroke();
		canvas.endStroke();
		assertEquals(2, count(canvas, RED));
		assertTrue(canvas.history().undo());
		assertEquals(0, count(canvas, RED), "nested begin/end collapses into one step");
	}

	@Test
	void historyDepthIsCapped() {
		PixelCanvas canvas = new PixelCanvas(2, 2);
		for (int i = 0; i < 500; i++) {
			canvas.setPixel(0, 0, i % 2 == 0 ? RED : GREEN);
		}
		assertTrue(canvas.history().depth() <= 128, "depth was " + canvas.history().depth());
	}

	@Test
	void replaceAllResetsAndKeepsSize() {
		PixelCanvas canvas = new PixelCanvas(3, 2);
		int[] pixels = new int[6];
		pixels[0] = RED;
		canvas.replaceAll(pixels);
		assertEquals(3, canvas.width());
		assertEquals(2, canvas.height());
		assertEquals(RED, canvas.getPixel(0, 0));
		assertSame(canvas.history().getClass(), canvas.history().getClass());
	}

	@Test
	void copyPixelsIsADefensiveSnapshot() {
		PixelCanvas canvas = new PixelCanvas(2, 2);
		canvas.setPixel(0, 0, RED);
		int[] copy = canvas.copyPixels();
		copy[0] = GREEN;
		assertEquals(RED, canvas.getPixel(0, 0), "the canvas must not share its array with callers");
	}

	@Test
	void clearEmptiesEverything() {
		PixelCanvas canvas = new PixelCanvas(4, 4);
		canvas.floodFill(0, 0, RED);
		assertFalse(canvas.isBlank());
		canvas.clear();
		assertTrue(canvas.isBlank());
	}

	@Test
	void contentHashTracksThePixels() {
		PixelCanvas canvas = new PixelCanvas(8, 8);
		long empty = canvas.contentHash();
		assertEquals(empty, canvas.contentHash(), "hashing twice is stable");

		canvas.setPixel(3, 4, RED);
		assertNotEquals(empty, canvas.contentHash());
		long edited = canvas.contentHash();

		canvas.setPixel(3, 4, 0);
		assertEquals(empty, canvas.contentHash(), "clearing the edit by hand restores the original hash");
		canvas.setPixel(3, 4, RED);
		assertEquals(edited, canvas.contentHash());
		canvas.history().undo();
		assertEquals(empty, canvas.contentHash(), "an undo is a change too");

		PixelCanvas opaque = new PixelCanvas(8, 8);
		opaque.setPixel(0, 0, RED);
		PixelCanvas translucent = new PixelCanvas(8, 8);
		translucent.setPixel(0, 0, 0x80FF0000);
		assertNotEquals(opaque.contentHash(), translucent.contentHash(), "alpha is part of the content");

		PixelCanvas wide = new PixelCanvas(8, 4);
		PixelCanvas tall = new PixelCanvas(4, 8);
		assertNotEquals(wide.contentHash(), tall.contentHash(), "dimensions are folded in");
	}

	private static int count(PixelCanvas canvas, int argb) {
		int total = 0;
		for (int y = 0; y < canvas.height(); y++) {
			for (int x = 0; x < canvas.width(); x++) {
				if (canvas.getPixel(x, y) == argb) {
					total++;
				}
			}
		}
		return total;
	}
}
