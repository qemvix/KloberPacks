package com.kloberpacks.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Vector-drawn icons.
 *
 * <p>Every glyph is built from lines and boxes instead of a sprite sheet, so icons stay sharp at any
 * GUI scale, need no texture atlas entries, and cannot look like stretched vanilla sprites. All glyphs
 * are designed on an 8-unit grid inside the requested box.
 */
public final class Icons {
	private Icons() {
	}

	/** Sidebar and category glyphs. */
	public enum Glyph {
		ARMOUR, TOOLS, WEAPONS, BLOCKS, ITEMS, MISC,
		PALETTE, CLOSE, APPLY, RESET, PLUS, MINUS, SEARCH, EXPORT, TRASH, PENCIL, ERASER, BUCKET,
		DROPPER, LINE, RECTANGLE, MIRROR_H, MIRROR_V, UNDO, REDO, ZOOM_IN, ZOOM_OUT, GRID, SAVE,
		BACK, PLAYER, TOGGLE, STAR, PRESET, EDITOR, INFO, WARNING, EYE, LAYER, COMPARE, SKIN, CHECKER,
		ARROW_LEFT, ARROW_RIGHT, ARROW_UP, ARROW_DOWN, FOLDER, DOTS, CHECK
	}

	public static void draw(GuiGraphicsExtractor graphics, Glyph glyph, int x, int y, int size, int color) {
		float unit = size / 8.0f;
		int cell = Math.max(1, Math.round(unit));
		// Snap to whole pixels so thin lines do not blur across two columns.
		int ox = x + Math.round((size - cell * 8) / 2.0f);
		int oy = y + Math.round((size - cell * 8) / 2.0f);
		switch (glyph) {
			case ARMOUR -> armour(graphics, ox, oy, cell, color);
			case TOOLS -> pickaxe(graphics, ox, oy, cell, color);
			case WEAPONS -> sword(graphics, ox, oy, cell, color);
			case BLOCKS -> cube(graphics, ox, oy, cell, color);
			case ITEMS -> apple(graphics, ox, oy, cell, color);
			case MISC -> sparkle(graphics, ox, oy, cell, color);
			case PALETTE -> palette(graphics, ox, oy, cell, color);
			case CLOSE -> cross(graphics, ox, oy, cell, color);
			case APPLY, CHECK -> check(graphics, ox, oy, cell, color);
			case RESET -> refresh(graphics, ox, oy, cell, color);
			case PLUS -> plus(graphics, ox, oy, cell, color);
			case MINUS -> rect(graphics, ox, oy + 3 * cell, 6, 1, cell, color);
			case SEARCH -> search(graphics, ox, oy, cell, color);
			case EXPORT, SAVE -> download(graphics, ox, oy, cell, color);
			case TRASH -> trash(graphics, ox, oy, cell, color);
			case PENCIL, EDITOR -> pencil(graphics, ox, oy, cell, color);
			case ERASER -> eraser(graphics, ox, oy, cell, color);
			case BUCKET -> bucket(graphics, ox, oy, cell, color);
			case DROPPER, EYE -> dropper(graphics, ox, oy, cell, color);
			case LINE -> diagonal(graphics, ox, oy, cell, color);
			case RECTANGLE, GRID -> outlineBox(graphics, ox, oy, cell, color);
			case MIRROR_H -> mirror(graphics, ox, oy, cell, color, true);
			case MIRROR_V -> mirror(graphics, ox, oy, cell, color, false);
			case UNDO -> undo(graphics, ox, oy, cell, color, true);
			case REDO -> undo(graphics, ox, oy, cell, color, false);
			case ZOOM_IN -> zoom(graphics, ox, oy, cell, color, true);
			case ZOOM_OUT -> zoom(graphics, ox, oy, cell, color, false);
			case BACK -> arrow(graphics, ox, oy, cell, color, true);
			case PLAYER -> player(graphics, ox, oy, cell, color);
			case TOGGLE -> toggle(graphics, ox, oy, cell, color);
			case STAR -> star(graphics, ox, oy, cell, color);
			case PRESET -> layers(graphics, ox, oy, cell, color);
			case LAYER -> layers(graphics, ox, oy, cell, color);
			case INFO -> info(graphics, ox, oy, cell, color);
			case WARNING -> warning(graphics, ox, oy, cell, color);
			case COMPARE, SKIN, CHECKER -> outlineBox(graphics, ox, oy, cell, color);
			case ARROW_LEFT -> arrow(graphics, ox, oy, cell, color, true);
			case ARROW_RIGHT -> arrow(graphics, ox, oy, cell, color, false);
			case ARROW_UP -> arrowVertical(graphics, ox, oy, cell, color, true);
			case ARROW_DOWN -> arrowVertical(graphics, ox, oy, cell, color, false);
			case FOLDER -> folder(graphics, ox, oy, cell, color);
			case DOTS -> dots(graphics, ox, oy, cell, color);
		}
	}

	// ---------------------------------------------------------------- glyphs

	private static void armour(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		// Helmet arch: thick top band with a hollow face opening.
		for (int row = 0; row < 3; row++) {
			int inset = row == 0 ? 2 : (row == 1 ? 1 : 0);
			rect(graphics, x + inset * c, y + row * c, 8 - inset * 2, 1, c, color);
		}
		rect(graphics, x, y + 3 * c, 2, 4, c, color);
		rect(graphics, x + 6 * c, y + 3 * c, 2, 4, c, color);
		rect(graphics, x + 2 * c, y + 6 * c, 4, 2, c, color);
	}

	private static void pickaxe(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 3 * c, y + 7 * c, x + 6 * c, y + 2 * c, c, color);
		line(graphics, x + 0 * c, y + 3 * c, x + 3 * c, y + 1 * c, c, color);
		line(graphics, x + 3 * c, y + 1 * c, x + 7 * c, y + 3 * c, c, color);
		rect(graphics, x + 2 * c, y + 4 * c, 2, 1, c, color);
	}

	private static void sword(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 6 * c, y + 1 * c, x + 2 * c, y + 5 * c, c, color);
		line(graphics, x + 5 * c, y + 1 * c, x + 2 * c, y + 4 * c, c, color);
		// crossguard
		line(graphics, x + 1 * c, y + 4 * c, x + 4 * c, y + 7 * c, c, color);
		// pommel
		rect(graphics, x + 0 * c, y + 7 * c, 1, 1, c, color);
		// tip
		rect(graphics, x + 6 * c, y + 0 * c, 1, 1, c, color);
	}

	private static void cube(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		// Isometric cube: top diamond plus two faces.
		for (int row = 0; row < 3; row++) {
			int inset = 2 - row;
			rect(graphics, x + (2 + inset) * c, y + row * c, 8 - 2 * inset - 4 + 4, 1, c, color);
		}
		for (int row = 0; row < 2; row++) {
			int inset = row;
			rect(graphics, x + (1 + inset) * c, y + (3 + row) * c, 2 - inset, 1, c, color);
			rect(graphics, x + (5 + inset) * c, y + (3 + row) * c, 2 - inset, 1, c, color);
		}
		line(graphics, x + 1 * c, y + 5 * c, x + 1 * c, y + 7 * c, c, color);
		line(graphics, x + 7 * c, y + 5 * c, x + 7 * c, y + 7 * c, c, color);
		line(graphics, x + 1 * c, y + 7 * c, x + 7 * c, y + 7 * c, c, color);
		line(graphics, x + 4 * c, y + 5 * c, x + 4 * c, y + 7 * c, c, color);
	}

	private static void apple(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		for (int row = 0; row < 5; row++) {
			int inset = row < 1 ? 2 : (row == 4 ? 2 : 1);
			rect(graphics, x + inset * c, y + (2 + row) * c, 8 - inset * 2, 1, c, color);
		}
		line(graphics, x + 4 * c, y + 2 * c, x + 5 * c, y + 0 * c, c, color);
		rect(graphics, x + 5 * c, y + 0 * c, 2, 1, c, color);
	}

	private static void sparkle(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		for (int i = 0; i < 4; i++) {
			rect(graphics, x + (3 + i) * c, y + (4 - i) * c, 1, 1, c, color);
			rect(graphics, x + (3 + i) * c, y + (4 + i) * c, 1, 1, c, color);
			rect(graphics, x + (4 - i) * c, y + (3 + i) * c, 1, 1, c, color);
			rect(graphics, x + (4 + i) * c, y + (3 + i) * c, 1, 1, c, color);
		}
		rect(graphics, x + 3 * c, y + 3 * c, 2, 2, c, color);
	}

	private static void star(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		sparkle(graphics, x, y, c, color);
	}

	private static void palette(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		Draw.circle(graphics, x + 4 * c, y + 4 * c, 4 * c, color);
		// Thumb hole
		Draw.circle(graphics, x + 4 * c, y + 6 * c, 1 * c, Theme.PANEL);
		int[] paint = {0xFFF16B78, 0xFFF5B942, 0xFF42D392, Theme.PURPLE_LIGHT};
		int[][] positions = {{2, 2}, {5, 2}, {2, 5}, {5, 4}};
		for (int i = 0; i < positions.length; i++) {
			Draw.circle(graphics, x + positions[i][0] * c, y + positions[i][1] * c, Math.max(1, c / 2), paint[i]);
		}
	}

	private static void cross(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 1 * c, y + 1 * c, x + 7 * c, y + 7 * c, c, color);
		line(graphics, x + 7 * c, y + 1 * c, x + 1 * c, y + 7 * c, c, color);
	}

	private static void check(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 1 * c, y + 4 * c, x + 3 * c, y + 6 * c, c, color);
		line(graphics, x + 3 * c, y + 6 * c, x + 7 * c, y + 1 * c, c, color);
	}

	private static void refresh(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		Draw.ring(graphics, x + 4 * c, y + 4 * c, 3 * c, c, color);
		rect(graphics, x + 4 * c, y + 0 * c, 2, 1, c, color);
		line(graphics, x + 6 * c, y + 1 * c, x + 7 * c, y + 2 * c, c, color);
	}

	private static void plus(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		rect(graphics, x + 3 * c, y + 1 * c, 2, 6, c, color);
		rect(graphics, x + 1 * c, y + 3 * c, 6, 2, c, color);
	}

	private static void search(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		Draw.ring(graphics, x + 3 * c, y + 3 * c, 3 * c, c, color);
		line(graphics, x + 6 * c, y + 6 * c, x + 7 * c, y + 7 * c, c, color);
	}

	private static void download(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 4 * c, y + 1 * c, x + 4 * c, y + 5 * c, c, color);
		line(graphics, x + 2 * c, y + 3 * c, x + 4 * c, y + 5 * c, c, color);
		line(graphics, x + 6 * c, y + 3 * c, x + 4 * c, y + 5 * c, c, color);
		line(graphics, x + 1 * c, y + 7 * c, x + 7 * c, y + 7 * c, c, color);
	}

	private static void trash(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 1 * c, y + 2 * c, x + 7 * c, y + 2 * c, c, color);
		line(graphics, x + 3 * c, y + 1 * c, x + 5 * c, y + 1 * c, c, color);
		line(graphics, x + 3 * c, y + 1 * c, x + 3 * c, y + 2 * c, c, color);
		line(graphics, x + 5 * c, y + 1 * c, x + 5 * c, y + 2 * c, c, color);
		line(graphics, x + 2 * c, y + 3 * c, x + 2 * c, y + 7 * c, c, color);
		line(graphics, x + 6 * c, y + 3 * c, x + 6 * c, y + 7 * c, c, color);
		line(graphics, x + 2 * c, y + 7 * c, x + 6 * c, y + 7 * c, c, color);
		line(graphics, x + 4 * c, y + 3 * c, x + 4 * c, y + 7 * c, c, color);
	}

	private static void pencil(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 6 * c, y + 1 * c, x + 2 * c, y + 5 * c, c, color);
		line(graphics, x + 7 * c, y + 2 * c, x + 3 * c, y + 6 * c, c, color);
		rect(graphics, x + 1 * c, y + 6 * c, 2, 1, c, color);
		rect(graphics, x + 1 * c, y + 7 * c, 1, 1, c, color);
	}

	private static void eraser(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 2 * c, y + 6 * c, x + 6 * c, y + 2 * c, c, color);
		line(graphics, x + 1 * c, y + 5 * c, x + 5 * c, y + 1 * c, c, color);
		line(graphics, x + 1 * c, y + 5 * c, x + 2 * c, y + 6 * c, c, color);
		line(graphics, x + 5 * c, y + 1 * c, x + 6 * c, y + 2 * c, c, color);
		line(graphics, x + 0 * c, y + 7 * c, x + 7 * c, y + 7 * c, c, color);
	}

	private static void bucket(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 1 * c, y + 3 * c, x + 3 * c, y + 7 * c, c, color);
		line(graphics, x + 3 * c, y + 7 * c, x + 6 * c, y + 5 * c, c, color);
		line(graphics, x + 6 * c, y + 5 * c, x + 5 * c, y + 1 * c, c, color);
		line(graphics, x + 5 * c, y + 1 * c, x + 1 * c, y + 3 * c, c, color);
		line(graphics, x + 7 * c, y + 2 * c, x + 7 * c, y + 4 * c, c, color);
	}

	private static void dropper(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 1 * c, y + 7 * c, x + 4 * c, y + 4 * c, c, color);
		line(graphics, x + 4 * c, y + 4 * c, x + 6 * c, y + 2 * c, c, color);
		line(graphics, x + 5 * c, y + 1 * c, x + 7 * c, y + 3 * c, c, color);
		line(graphics, x + 6 * c, y + 0 * c, x + 7 * c, y + 1 * c, c, color);
	}

	private static void diagonal(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		line(graphics, x + 1 * c, y + 6 * c, x + 7 * c, y + 1 * c, c, color);
	}

	private static void outlineBox(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		graphics.horizontalLine(x + c, x + 7 * c, y + c, color);
		graphics.horizontalLine(x + c, x + 7 * c, y + 6 * c, color);
		graphics.verticalLine(x + c, y + c, y + 6 * c, color);
		graphics.verticalLine(x + 7 * c, y + c, y + 6 * c, color);
	}

	private static void mirror(GuiGraphicsExtractor graphics, int x, int y, int c, int color, boolean horizontal) {
		if (horizontal) {
			graphics.verticalLine(x + 4 * c, y + c, y + 7 * c, color);
			line(graphics, x + 1 * c, y + 2 * c, x + 3 * c, y + 4 * c, c, color);
			line(graphics, x + 3 * c, y + 4 * c, x + 1 * c, y + 6 * c, c, color);
			line(graphics, x + 7 * c, y + 2 * c, x + 5 * c, y + 4 * c, c, color);
			line(graphics, x + 5 * c, y + 4 * c, x + 7 * c, y + 6 * c, c, color);
		} else {
			graphics.horizontalLine(x + c, x + 7 * c, y + 4 * c, color);
			line(graphics, x + 2 * c, y + 1 * c, x + 4 * c, y + 3 * c, c, color);
			line(graphics, x + 4 * c, y + 3 * c, x + 6 * c, y + 1 * c, c, color);
			line(graphics, x + 2 * c, y + 7 * c, x + 4 * c, y + 5 * c, c, color);
			line(graphics, x + 4 * c, y + 5 * c, x + 6 * c, y + 7 * c, c, color);
		}
	}

	private static void undo(GuiGraphicsExtractor graphics, int x, int y, int c, int color, boolean left) {
		int flip = left ? 0 : 4 * c;
		int sign = left ? 1 : -1;
		line(graphics, x + 4 * c + flip * sign / Math.max(1, Math.abs(sign)), y + 2 * c, x + 4 * c, y + 2 * c, c, color);
		Draw.ring(graphics, x + (left ? 5 : 3) * c, y + 5 * c, 2 * c, c, color);
		line(graphics, x + (left ? 2 : 6) * c, y + 3 * c, x + (left ? 1 : 7) * c, y + 4 * c, c, color);
	}

	private static void zoom(GuiGraphicsExtractor graphics, int x, int y, int c, int color, boolean in) {
		search(graphics, x, y, c, color);
		if (in) {
			plusSmall(graphics, x + 3 * c, y + 3 * c, c, color);
		} else {
			rect(graphics, x + 2 * c, y + 3 * c, 2, 1, c, color);
		}
	}

	private static void plusSmall(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		rect(graphics, x + 1 * c, y + 0 * c, 1, 3, c, color);
		rect(graphics, x + 0 * c, y + 1 * c, 3, 1, c, color);
	}

	private static void arrow(GuiGraphicsExtractor graphics, int x, int y, int c, int color, boolean left) {
		int tip = left ? 1 : 7;
		int tail = left ? 7 : 1;
		line(graphics, x + tail * c, y + 4 * c, x + tip * c, y + 4 * c, c, color);
		line(graphics, x + tip * c, y + 4 * c, x + (left ? 3 : 5) * c, y + 2 * c, c, color);
		line(graphics, x + tip * c, y + 4 * c, x + (left ? 3 : 5) * c, y + 6 * c, c, color);
	}

	private static void arrowVertical(GuiGraphicsExtractor graphics, int x, int y, int c, int color, boolean up) {
		int tip = up ? 1 : 7;
		int tail = up ? 7 : 1;
		line(graphics, x + 4 * c, y + tail * c, x + 4 * c, y + tip * c, c, color);
		line(graphics, x + 4 * c, y + tip * c, x + 2 * c, y + (up ? 3 : 5) * c, c, color);
		line(graphics, x + 4 * c, y + tip * c, x + 6 * c, y + (up ? 3 : 5) * c, c, color);
	}

	private static void folder(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		rect(graphics, x, y + 2 * c, 3, 1, c, color);
		outlineBox(graphics, x, y + 3 * c, c, color);
		rect(graphics, x, y + 7 * c, 8, 1, c, color);
	}

	private static void dots(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		for (int i = 0; i < 3; i++) {
			drawDot(graphics, x + (1 + i * 3) * c, y + 4 * c, Math.max(1, c), color);
		}
	}

	private static void drawDot(GuiGraphicsExtractor graphics, int x, int y, int size, int color) {
		graphics.fill(x, y, x + size, y + size, color);
	}

	private static void player(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		Draw.circle(graphics, x + 4 * c, y + 2 * c, 2 * c, color);
		rect(graphics, x + 2 * c, y + 4 * c, 4, 3, c, color);
		line(graphics, x + 2 * c, y + 7 * c, x + 2 * c, y + 5 * c, c, color);
		line(graphics, x + 6 * c, y + 7 * c, x + 6 * c, y + 5 * c, c, color);
	}

	private static void toggle(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		Draw.roundedRect(graphics, x, y + 2 * c, 8 * c, 4 * c, c, color);
		Draw.circle(graphics, x + 5 * c, y + 4 * c, c, Theme.PANEL);
	}

	private static void layers(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		for (int i = 0; i < 3; i++) {
			int inset = i;
			rect(graphics, x + inset * c, y + (1 + i * 2) * c, 8 - 2 * inset, 1, c, color);
		}
	}

	private static void info(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		Draw.ring(graphics, x + 4 * c, y + 4 * c, 3 * c, c, color);
		rect(graphics, x + 4 * c, y + 3 * c, 1, 3, c, color);
		rect(graphics, x + 4 * c, y + 2 * c, 1, 1, c, color);
	}

	private static void warning(GuiGraphicsExtractor graphics, int x, int y, int c, int color) {
		for (int row = 0; row < 7; row++) {
			int half = Math.max(1, row / 2 + (row > 3 ? 1 : 0));
			rect(graphics, x + (4 - half) * c, y + (1 + row) * c, half * 2, 1, c, color);
		}
		rect(graphics, x + 4 * c, y + 3 * c, 1, 3, c, color);
	}

	// ---------------------------------------------------------------- primitives

	private static void rect(GuiGraphicsExtractor graphics, int x, int y, int cellsWide, int cellsHigh,
			int cell, int color) {
		graphics.fill(x, y, x + cellsWide * cell, y + cellsHigh * cell, color);
	}

	/** Bresenham line with a square brush, so every glyph keeps its pixel grid. */
	private static void line(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int thickness, int color) {
		int dx = Math.abs(x1 - x0);
		int dy = -Math.abs(y1 - y0);
		int sx = x0 < x1 ? thickness : -thickness;
		int sy = y0 < y1 ? thickness : -thickness;
		int err = dx + dy;
		int x = x0;
		int y = y0;
		while (true) {
			graphics.fill(x, y, x + thickness, y + thickness, color);
			if (x == x1 && y == y1) {
				break;
			}
			int twice = 2 * err;
			if (twice >= dy) {
				err += dy;
				x += sx;
			}
			if (twice <= dx) {
				err += dx;
				y += sy;
			}
		}
	}
}
