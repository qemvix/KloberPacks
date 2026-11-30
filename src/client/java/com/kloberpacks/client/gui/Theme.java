package com.kloberpacks.client.gui;

import com.kloberpacks.util.ColourUtil;

/**
 * The single source of colour and metric truth for KloberPacks' UI.
 *
 * <p>Colours are ARGB. Every widget reads from here rather than carrying its own constants, which is
 * what keeps six categories, three screens and a dozen widgets looking like one product.
 */
public final class Theme {
	// Backgrounds
	public static final int BACKGROUND = 0xFF101018;
	public static final int BACKGROUND_SECONDARY = 0xFF171622;
	public static final int PANEL = 0xFF1D1B2B;
	public static final int PANEL_ELEVATED = 0xFF252238;
	public static final int PANEL_DEEP = 0xFF141220;
	public static final int CARD = 0xFF211E31;
	public static final int CARD_HOVER = 0xFF2B2742;
	public static final int CARD_SELECTED = 0xFF322A55;

	// Accents
	public static final int PURPLE = 0xFF8B5CF6;
	public static final int PURPLE_LIGHT = 0xFFA78BFA;
	public static final int PURPLE_DEEP = 0xFF7045D8;
	public static final int PURPLE_SURFACE = 0xFF2A2145;
	public static final int PURPLE_GLOW = 0x338B5CF6;

	// Lines and text
	public static final int BORDER = 0xFF343047;
	public static final int BORDER_SOFT = 0x66343047;
	public static final int TEXT = 0xFFF5F3FF;
	public static final int TEXT_SECONDARY = 0xFFAAA5BD;
	public static final int TEXT_DISABLED = 0xFF696477;
	public static final int TEXT_ON_ACCENT = 0xFFFFFFFF;

	// Status
	public static final int SUCCESS = 0xFF42D392;
	public static final int WARNING = 0xFFF5B942;
	public static final int ERROR = 0xFFF16B78;

	// Transparency used for the dim layer behind the screen and dialogs
	public static final int DIM = 0xB406060A;
	public static final int SHADOW = 0x40000000;
	public static final int SHADOW_SOFT = 0x22000000;

	// Checkerboard for transparent texture areas
	public static final int CHECKER_DARK = 0xFF2A2838;
	public static final int CHECKER_LIGHT = 0xFF35324A;

	// Metrics (GUI pixels)
	public static final int RADIUS_PANEL = 7;
	public static final int RADIUS_CARD = 5;
	public static final int RADIUS_BUTTON = 5;
	public static final int RADIUS_CHIP = 6;
	public static final int SPACING = 4;
	public static final int CARD_SIZE = 26;
	public static final int CARD_GAP = 3;

	private Theme() {
	}

	public static int withAlpha(int rgb, int alpha) {
		return ColourUtil.argb(alpha, ColourUtil.red(rgb), ColourUtil.green(rgb), ColourUtil.blue(rgb));
	}

	/** Purple-to-deep-purple gradient pair used by primary buttons and the active sidebar row. */
	public static int accentTop() {
		return PURPLE;
	}

	public static int accentBottom() {
		return PURPLE_DEEP;
	}
}
