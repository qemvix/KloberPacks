package com.kloberpacks.editor;

/**
 * Canvas operations expressed without Minecraft types so they can be unit tested outside the game.
 *
 * <p>Colours are 32-bit ARGB: {@code 0x00000000} is a fully transparent pixel (the eraser's value),
 * {@code 0xFFRRGGBB} is opaque.
 */
public enum DrawingTool {
	PENCIL("Pencil", "Paint single pixels"),
	ERASER("Eraser", "Set pixels to transparent"),
	FILL("Fill", "Flood-fill the connected area"),
	EYEDROPPER("Picker", "Copy a colour from the canvas"),
	LINE("Line", "Draw a straight line between two points"),
	RECTANGLE("Rectangle", "Draw a filled or outlined rectangle");

	private final String displayName;
	private final String hint;

	DrawingTool(String displayName, String hint) {
		this.displayName = displayName;
		this.hint = hint;
	}

	public String displayName() {
		return this.displayName;
	}

	public String hint() {
		return this.hint;
	}

	public boolean isDragTool() {
		return this == PENCIL || this == ERASER;
	}

	public boolean needsSecondPoint() {
		return this == LINE || this == RECTANGLE;
	}

	public DrawingTool next() {
		DrawingTool[] values = values();
		return values[(this.ordinal() + 1) % values.length];
	}

	public DrawingTool previous() {
		DrawingTool[] values = values();
		return values[(this.ordinal() - 1 + values.length) % values.length];
	}
}
