package com.kloberpacks.editor;

import com.kloberpacks.util.ColourUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Mutable colour state for the pixel editor: the active colour, its alpha, the hex/RGB input buffers
 * and the recent-colour list.
 *
 * <p>Kept separate from {@link PixelCanvas} so the colour inputs can be validated (and unit tested)
 * without touching pixel data. Invalid input never changes the active colour; it only marks the text
 * as invalid so the UI can show why.
 */
public final class ColourManager {
	private static final int RECENT_LIMIT = 12;

	private int argb = 0xFF8B5CF6;
	private int alpha = 255;
	private String hexBuffer = "#8B5CF6";
	private String redBuffer = "139";
	private String greenBuffer = "92";
	private String blueBuffer = "246";
	private boolean inputValid = true;
	private final List<Integer> recent = new ArrayList<>();

	public int argb() {
		return ColourUtil.withAlpha(this.argb, this.alpha);
	}

	/** Colour with full alpha, for swatch display and palette comparison. */
	public int baseRgb() {
		return this.argb & 0xFFFFFF;
	}

	public int alpha() {
		return this.alpha;
	}

	public void setAlpha(int value) {
		this.alpha = ColourUtil.clamp(value);
		syncFromRgb();
	}

	public boolean inputValid() {
		return this.inputValid;
	}

	public String hexBuffer() {
		return this.hexBuffer;
	}

	public String redBuffer() {
		return this.redBuffer;
	}

	public String greenBuffer() {
		return this.greenBuffer;
	}

	public String blueBuffer() {
		return this.blueBuffer;
	}

	/** @return true when the text parsed and the active colour changed */
	public boolean applyHex(String text) {
		Integer parsed = ColourUtil.tryParseHex(text);
		if (parsed == null) {
			this.inputValid = false;
			this.hexBuffer = text;
			return false;
		}
		this.inputValid = true;
		this.alpha = ColourUtil.alpha(parsed);
		this.argb = 0xFF000000 | (parsed & 0xFFFFFF);
		this.hexBuffer = ColourUtil.toHex(this.argb);
		syncChannels();
		return true;
	}

	/** @return true when all three channels were 0-255 numbers */
	public boolean applyRgb(String red, String green, String blue) {
		Integer r = parseChannel(red);
		Integer g = parseChannel(green);
		Integer b = parseChannel(blue);
		this.redBuffer = red;
		this.greenBuffer = green;
		this.blueBuffer = blue;
		if (r == null || g == null || b == null) {
			this.inputValid = false;
			return false;
		}
		this.inputValid = true;
		this.argb = ColourUtil.rgb(r, g, b);
		this.hexBuffer = ColourUtil.toHex(this.argb);
		return true;
	}

	public void setColor(int argb) {
		this.argb = 0xFF000000 | (argb & 0xFFFFFF);
		this.alpha = argb == 0 ? 0 : ColourUtil.alpha(argb) == 0 ? 255 : ColourUtil.alpha(argb);
		this.inputValid = true;
		syncFromRgb();
		syncChannels();
		pushRecent(argb);
	}

	/** Set without touching the recent list (used when restoring a saved session). */
	public void restoreColour(int argb) {
		this.argb = 0xFF000000 | (argb & 0xFFFFFF);
		this.alpha = ColourUtil.alpha(argb) == 0 ? 255 : ColourUtil.alpha(argb);
		syncFromRgb();
		syncChannels();
	}

	public void pushRecent(int argb) {
		if (argb == 0) {
			return;
		}
		int rgb = 0xFF000000 | (argb & 0xFFFFFF);
		this.recent.removeIf(existing -> existing == rgb);
		this.recent.add(0, rgb);
		while (this.recent.size() > RECENT_LIMIT) {
			this.recent.remove(this.recent.size() - 1);
		}
	}

	public List<Integer> recent() {
		return List.copyOf(this.recent);
	}

	public void restoreRecent(List<Integer> values) {
		this.recent.clear();
		if (values != null) {
			for (Integer value : values) {
				if (value != null && value != 0) {
					this.recent.add(0xFF000000 | (value & 0xFFFFFF));
				}
				if (this.recent.size() >= RECENT_LIMIT) {
					break;
				}
			}
		}
	}

	private void syncFromRgb() {
		this.hexBuffer = ColourUtil.toHex(ColourUtil.withAlpha(this.argb, this.alpha));
	}

	private void syncChannels() {
		this.redBuffer = String.valueOf(ColourUtil.red(this.argb));
		this.greenBuffer = String.valueOf(ColourUtil.green(this.argb));
		this.blueBuffer = String.valueOf(ColourUtil.blue(this.argb));
	}

	private static Integer parseChannel(String text) {
		if (text == null) {
			return null;
		}
		try {
			int value = Integer.parseInt(text.trim());
			return value < 0 || value > 255 ? null : value;
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
