package com.kloberpacks.editor;

import com.kloberpacks.util.ColourUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * The colour set offered by the pixel editor.
 *
 * <p>Rows are grouped the way texture artists think about Minecraft: greyscale, the 16 dye colours,
 * the ore/material tints used by tools and armour, and the transparent/mask row. Everything is plain
 * ARGB so the palette can be unit tested and reused by the swatch strip.
 */
public final class Palette {
	private static final int[] GREYSCALE = {
			0xFF000000, 0xFF1A1A1A, 0xFF333333, 0xFF4D4D4D, 0xFF666666, 0xFF808080,
			0xFF999999, 0xFFB3B3B3, 0xFFCCCCCC, 0xFFE5E5E5, 0xFFFFFFFF, 0xFFF0F0F0
	};

	/** Vanilla dye colours, in the order Minecraft lists them. */
	private static final int[] DYES = {
			0xFF000000, // black
			0xFF555555, // gray
			0xFFAAAAAA, // light gray
			0xFFFFFFFF, // white
			0xFFF9801D, // orange
			0xFFC74E33, // red (glazed terracotta family)
			0xFFFF555E, // red-ish highlight
			0xFFDC1D3E, // crimson
			0xFFE94AA6, // magenta
			0xFFC084FC, // purple (accent)
			0xFF5539AA, // blue-violet
			0xFF3C44AA, // blue
			0xFF169C9C, // cyan
			0xFF10B981, // teal
			0xFF33AE50, // green
			0xFF84D246, // lime
			0xFFFFD83D, // yellow
			0xFFF8C623, // gold
			0xFF996600, // brown
			0xFF7C5226  // dark brown
	};

	/** Metal and gem tints that show up in tools, weapons and armour. */
	private static final int[] MATERIALS = {
			0xFFB7B7B7, // iron
			0xFFA8A8A8, // iron shadow
			0xFF2F2F2F, // netherite
			0xFF4A4A4A, // netherite highlight
			0xFF4EE6E0, // diamond
			0xFF2BB8B2, // diamond shadow
			0xFFFCD75F, // gold
			0xFFC9A227, // gold shadow
			0xFF8B8D88, // chainmail base
			0xFF6D7067, // chainmail shadow
			0xFFA9713C, // copper
			0xFF7AC4B8, // oxidised copper
			0xFFC69C6D, // leather
			0xFF8A5A2B, // leather shadow
			0xFFE2D5A5, // wood
			0xFF9C7B42, // wood shadow
			0xFF7B4BC0, // amethyst
			0xFF3FBF6F, // emerald
			0xFF2D6DF7, // lapis
			0xFF9A6A3A // netherite scrap-ish brown
	};

	private static final int[] SKIN = {
			0xFFEAC2A8, 0xFFD8A484, 0xFFB8825E, 0xFF8D5A34, 0xFF6B4226, 0xFF3F2A1C,
			0xFFF6D7C0, 0xFFE0B394, 0xFFC68F66, 0xFF9E6B41, 0xFF7A4C2A, 0xFF2B1C12
	};

	private Palette() {
	}

	public static List<int[]> groups() {
		return List.of(new int[]{0x00000000, 0x00000000, 0x00000000, 0x00000000}, GREYSCALE, DYES, MATERIALS, SKIN);
	}

	/** Flat list for the "all swatches" grid; the transparent entry comes first. */
	public static List<Integer> flat() {
		List<Integer> out = new ArrayList<>();
		out.add(0x00000000);
		for (int[] group : groups()) {
			for (int colour : group) {
				if (colour != 0x00000000) {
					out.add(colour);
				}
			}
		}
		return out;
	}

	public static int[] greyscale() {
		return GREYSCALE.clone();
	}

	public static int[] materials() {
		return MATERIALS.clone();
	}

}
