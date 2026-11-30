package com.kloberpacks.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** Drawing primitives the design system needs but Minecraft does not provide: rounded panels, shadows, gradients, chevrons. */
public final class Draw {
	private Draw() {
	}

	/** Rounded rectangle with all four corners curved. */
	public static void roundedRect(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
			int radius, int color) {
		if (width <= 0 || height <= 0) {
			return;
		}
		int radius2 = Math.max(0, Math.min(radius, Math.min(width / 2, height / 2)));
		if (radius2 == 0) {
			graphics.fill(x, y, x + width, y + height, color);
			return;
		}
		for (int row = 0; row < radius2; row++) {
			int inset = cornerInset(radius2, row);
			graphics.fill(x + inset, y + row, x + width - inset, y + row + 1, color);
			graphics.fill(x + inset, y + height - 1 - row, x + width - inset, y + height - row, color);
		}
		graphics.fill(x, y + radius2, x + width, y + height - radius2, color);
	}

	/** Rounded rectangle outline, one pixel wide, following the corner curve. */
	public static void roundedOutline(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
			int radius, int color) {
		if (width <= 1 || height <= 1) {
			return;
		}
		int r = Math.max(0, Math.min(radius, Math.min(width / 2, height / 2)));
		if (r == 0) {
			graphics.outline(x, y, width, height, color);
			return;
		}
		for (int row = 0; row < r; row++) {
			int inset = cornerInset(r, row);
			graphics.horizontalLine(x + inset, x + width - inset - 1, y + row, color);
			graphics.horizontalLine(x + inset, x + width - inset - 1, y + height - 1 - row, color);
		}
		graphics.verticalLine(x, y + r, y + height - r - 1, color);
		graphics.verticalLine(x + width - 1, y + r, y + height - r - 1, color);
		graphics.horizontalLine(x + r, x + width - r - 1, y, color);
		graphics.horizontalLine(x + r, x + width - r - 1, y + height - 1, color);
	}

	/** Panel with a soft drop shadow, an outline and an optional inner highlight. */
	public static void panel(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
			int radius, int fill, int outline) {
		roundedRect(graphics, x + 1, y + 2, width, height, radius, Theme.SHADOW_SOFT);
		roundedRect(graphics, x, y, width, height, radius, fill);
		if (outline != 0) {
			roundedOutline(graphics, x, y, width, height, radius, outline);
		}
	}

	/** Vertical gradient inside a rounded rectangle, used by primary buttons. */
	public static void roundedGradient(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
			int radius, int top, int bottom) {
		int r = Math.max(0, Math.min(radius, Math.min(width / 2, height / 2)));
		for (int row = 0; row < height; row++) {
			float t = height <= 1 ? 0.0f : (float) row / (height - 1);
			int color = com.kloberpacks.util.ColourUtil.blend(top, bottom, t);
			int inset = 0;
			if (row < r) {
				inset = cornerInset(r, row);
			} else if (row >= height - r) {
				inset = cornerInset(r, height - 1 - row);
			}
			graphics.fill(x + inset, y + row, x + width - inset, y + row + 1, color);
		}
	}

	/** Horizontal gradient between two colours (the alpha slider track). */
	public static void gradientHorizontal(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
			int left, int right) {
		for (int column = 0; column < width; column++) {
			float t = width <= 1 ? 0.0f : (float) column / (width - 1);
			graphics.fill(x + column, y, x + column + 1, y + height,
					com.kloberpacks.util.ColourUtil.blend(left, right, t));
		}
	}

	/** Vertical gradient between two colours across a rectangle (backgrounds, headers). */
	public static void gradientVertical(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
			int top, int bottom) {
		for (int row = 0; row < height; row++) {
			float t = height <= 1 ? 0.0f : (float) row / (height - 1);
			graphics.fill(x, y + row, x + width, y + row + 1, com.kloberpacks.util.ColourUtil.blend(top, bottom, t));
		}
	}

	/**
	 * How far the first pixel of a corner row sits from the box edge.
	 *
	 * <p>Uses the circle equation with a half-pixel sample offset, which is what makes the curve look
	 * even at radius 5-8 instead of stepping.
	 */
	private static int cornerInset(int radius, int row) {
		float dy = radius - row - 0.5f;
		float dx = (float) Math.sqrt(Math.max(0.0, (double) radius * radius - (double) dy * dy));
		return (int) Math.ceil(radius - dx);
	}

	public static void circle(GuiGraphicsExtractor graphics, int centerX, int centerY, int radius, int color) {
		for (int y = -radius; y <= radius; y++) {
			int width = (int) Math.floor(Math.sqrt(Math.max(0.0, (double) radius * radius - (double) y * y)));
			graphics.fill(centerX - width, centerY + y, centerX + width + 1, centerY + y + 1, color);
		}
	}

	public static void ring(GuiGraphicsExtractor graphics, int centerX, int centerY, int radius, int thickness, int color) {
		for (int y = -radius; y <= radius; y++) {
			float outer = (float) Math.sqrt(Math.max(0.0, (double) radius * radius - (double) y * y));
			int innerRadius = radius - thickness;
			float inner = innerRadius <= 0 ? 0.0f
					: (float) Math.sqrt(Math.max(0.0, (double) innerRadius * innerRadius - (double) y * y));
			if (outer > 0) {
				graphics.fill(centerX - (int) outer, centerY + y, centerX + (int) outer + 1, centerY + y + 1, color);
				if (inner > 0) {
					graphics.fill(centerX - (int) inner, centerY + y, centerX + (int) inner + 1, centerY + y + 1,
							Theme.BACKGROUND);
				}
			}
		}
	}

	/** Transparent-texture checkerboard, drawn behind thumbnails. */
	public static void checker(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int cell) {
		for (int row = 0; row * cell < height; row++) {
			for (int col = 0; col * cell < width; col++) {
				int color = ((row + col) & 1) == 0 ? Theme.CHECKER_DARK : Theme.CHECKER_LIGHT;
				graphics.fill(x + col * cell, y + row * cell,
						x + Math.min(width, (col + 1) * cell), y + Math.min(height, (row + 1) * cell), color);
			}
		}
	}

	public static void separator(GuiGraphicsExtractor graphics, int x, int y, int width, int color) {
		graphics.fill(x, y, x + width, y + 1, color);
	}

	/** Left-aligned text with an optional shadow, matching the reference's crisp labels. */
	public static void text(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int color) {
		if (text == null || text.isEmpty()) {
			return;
		}
		graphics.text(font, text, x + 1, y + 1, Theme.withAlpha(0xFF000000, 140));
		graphics.text(font, text, x, y, color);
	}

	public static void text(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int color) {
		graphics.text(font, text, x, y, color);
	}

	public static void centeredText(GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int y,
			int color) {
		if (text == null) {
			return;
		}
		graphics.text(font, text, centerX - font.width(text) / 2, y, color);
	}

	public static void textRight(GuiGraphicsExtractor graphics, Font font, Component text, int right, int y,
			int color) {
		if (text == null) {
			return;
		}
		graphics.text(font, text, right - font.width(text), y, color);
	}

	public static int textWidth(Font font, Component text) {
		return text == null ? 0 : font.width(text);
	}

	public static void centeredText(GuiGraphicsExtractor graphics, Font font, String text, int centerX, int y, int color) {
		if (text == null || text.isEmpty()) {
			return;
		}
		graphics.centeredText(font, text, centerX, y, color);
	}

	public static void textRight(GuiGraphicsExtractor graphics, Font font, String text, int right, int y, int color) {
		if (text == null || text.isEmpty()) {
			return;
		}
		graphics.text(font, text, right - font.width(text), y, color);
	}

	/** Word-wrapped paragraph; returns the height consumed so callers can lay out below it. */
	public static int wrapped(GuiGraphicsExtractor graphics, Font font, String text, int x, int y,
			int width, int color, int lineHeight) {
		if (text == null || text.isEmpty()) {
			return 0;
		}
		List<FormattedCharSequence> lines = font.split(Component.literal(text), Math.max(20, width));
		int row = 0;
		for (FormattedCharSequence line : lines) {
			graphics.text(font, line, x, y + row * lineHeight, color);
			row++;
		}
		return row * lineHeight;
	}

	/** Chevron arrow used by the row navigation buttons. */
	public static void chevron(GuiGraphicsExtractor graphics, int centerX, int centerY, boolean pointLeft,
			int size, int color) {
		for (int i = 0; i < size; i++) {
			int thickness = i < size - 1 ? 1 : 2;
			int y = centerY - size / 2 + i;
			int x = pointLeft ? centerX + size / 2 - i : centerX - size / 2 + i;
			graphics.fill(x, y, x + thickness, y + 1, color);
		}
	}

	/** Scissor helper that always pairs, even when a widget throws mid-draw. */
	public static void withScissor(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
			Runnable drawing) {
		graphics.enableScissor(x, y, x + width, y + height);
		try {
			drawing.run();
		} finally {
			graphics.disableScissor();
		}
	}

	public static ScreenRectangle rect(int x, int y, int width, int height) {
		return new ScreenRectangle(x, y, width, height);
	}
}
