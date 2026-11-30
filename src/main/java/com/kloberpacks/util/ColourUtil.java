package com.kloberpacks.util;

import java.util.Locale;

/** Colour parsing/formatting shared by the pixel editor and the UI. */
public final class ColourUtil {
	private ColourUtil() {
	}

	/**
	 * Accept {@code FFFFFF}, {@code #FFFFFF}, {@code fff}, {@code #abc} and {@code FF0000FF} (ARGB).
	 *
	 * @return ARGB, or -1 when the text is not a colour
	 */
	public static int parseHex(String text) {
		Integer parsed = tryParseHex(text);
		return parsed == null ? -1 : parsed;
	}

	/**
	 * Preferred check for callers: a valid colour usually has the top bit set, so any negative-number
	 * sentinel would collide with a real colour such as {@code #FFFFFF}.
	 *
	 * @return the ARGB value, or {@code null} when the text is not a 3, 6 or 8 digit hex colour
	 */
	public static Integer tryParseHex(String text) {
		if (text == null) {
			return null;
		}
		String value = text.trim();
		if (value.startsWith("#")) {
			value = value.substring(1);
		}
		if (value.isEmpty()) {
			return null;
		}
		for (int i = 0; i < value.length(); i++) {
			if (Character.digit(value.charAt(i), 16) < 0) {
				return null;
			}
		}
		int rgb;
		switch (value.length()) {
			case 3 -> {
				int r = Character.digit(value.charAt(0), 16);
				int g = Character.digit(value.charAt(1), 16);
				int b = Character.digit(value.charAt(2), 16);
				rgb = (r * 0x11 << 16) | (g * 0x11 << 8) | b * 0x11;
			}
			case 6 -> rgb = Integer.parseInt(value, 16) & 0xFFFFFF;
			case 8 -> {
				long packed = Long.parseLong(value, 16);
				int alpha = (int) ((packed >> 24) & 0xFF);
				return (alpha << 24) | (int) (packed & 0xFFFFFF);
			}
			default -> {
				return null;
			}
		}
		return 0xFF000000 | rgb;
	}

	/**
	 * Format check, separate from {@link #parseHex} because a parsed colour is usually a negative int and
	 * the failure marker (-1) is itself a legal colour (opaque white).
	 */
	public static boolean isHex(String text) {
		if (text == null) {
			return false;
		}
		String value = text.trim();
		if (value.startsWith("#")) {
			value = value.substring(1);
		}
		if (value.length() != 3 && value.length() != 6 && value.length() != 8) {
			return false;
		}
		for (int i = 0; i < value.length(); i++) {
			if (Character.digit(value.charAt(i), 16) < 0) {
				return false;
			}
		}
		return true;
	}

	public static String toHex(int argb) {
		return String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF);
	}

	public static String toHexWithAlpha(int argb) {
		return String.format(Locale.ROOT, "#%08X", argb);
	}

	public static int rgb(int red, int green, int blue) {
		return 0xFF000000 | (clamp(red) << 16) | (clamp(green) << 8) | clamp(blue);
	}

	public static int argb(int alpha, int red, int green, int blue) {
		return (clamp(alpha) << 24) | (clamp(red) << 16) | (clamp(green) << 8) | clamp(blue);
	}

	public static int alpha(int argb) {
		return (argb >>> 24) & 0xFF;
	}

	public static int red(int argb) {
		return (argb >> 16) & 0xFF;
	}

	public static int green(int argb) {
		return (argb >> 8) & 0xFF;
	}

	public static int blue(int argb) {
		return argb & 0xFF;
	}

	public static int withAlpha(int argb, int alpha) {
		return (clamp(alpha) << 24) | (argb & 0xFFFFFF);
	}

	/** HSV with h in [0,360), s and v in [0,1]. */
	public static float[] toHsv(int argb) {
		float r = red(argb) / 255.0f;
		float g = green(argb) / 255.0f;
		float b = blue(argb) / 255.0f;
		float max = Math.max(r, Math.max(g, b));
		float min = Math.min(r, Math.min(g, b));
		float delta = max - min;
		float hue = 0.0f;
		if (delta > 1.0e-6f) {
			if (max == r) {
				hue = 60.0f * (((g - b) / delta) % 6.0f);
			} else if (max == g) {
				hue = 60.0f * ((b - r) / delta + 2.0f);
			} else {
				hue = 60.0f * ((r - g) / delta + 4.0f);
			}
		}
		if (hue < 0.0f) {
			hue += 360.0f;
		}
		float saturation = max <= 1.0e-6f ? 0.0f : delta / max;
		return new float[]{hue, saturation, max};
	}

	public static int fromHsv(float hue, float saturation, float value) {
		float h = ((hue % 360.0f) + 360.0f) % 360.0f / 60.0f;
		int i = (int) Math.floor(h);
		float f = h - i;
		float p = value * (1.0f - saturation);
		float q = value * (1.0f - saturation * f);
		float t = value * (1.0f - saturation * (1.0f - f));
		float r;
		float g;
		float b;
		switch (i % 6) {
			case 0 -> {
				r = value;
				g = t;
				b = p;
			}
			case 1 -> {
				r = q;
				g = value;
				b = p;
			}
			case 2 -> {
				r = p;
				g = value;
				b = t;
			}
			case 3 -> {
				r = p;
				g = q;
				b = value;
			}
			case 4 -> {
				r = t;
				g = p;
				b = value;
			}
			default -> {
				r = value;
				g = p;
				b = q;
			}
		}
		return rgb(Math.round(r * 255.0f), Math.round(g * 255.0f), Math.round(b * 255.0f));
	}

	/** Perceptual luminance, used to pick readable text on coloured backgrounds. */
	public static float luminance(int argb) {
		return (0.2126f * red(argb) + 0.7152f * green(argb) + 0.0722f * blue(argb)) / 255.0f;
	}

	public static int readableText(int background) {
		return luminance(background) > 0.55f ? 0xFF101018 : 0xFFF5F3FF;
	}

	/** Blend two ARGB colours, honouring both alphas. {@code t} in [0,1]. */
	public static int blend(int from, int to, float t) {
		float k = Math.max(0.0f, Math.min(1.0f, t));
		int a = Math.round(alpha(from) + (alpha(to) - alpha(from)) * k);
		int r = Math.round(red(from) + (red(to) - red(from)) * k);
		int g = Math.round(green(from) + (green(to) - green(from)) * k);
		int b = Math.round(blue(from) + (blue(to) - blue(from)) * k);
		return argb(a, r, g, b);
	}

	/** Multiply an ARGB colour by a brightness factor, keeping alpha. */
	public static int scale(int argb, float factor) {
		return argb(alpha(argb),
				Math.round(red(argb) * factor),
				Math.round(green(argb) * factor),
				Math.round(blue(argb) * factor));
	}

	public static int clamp(int value) {
		return Math.max(0, Math.min(255, value));
	}
}
