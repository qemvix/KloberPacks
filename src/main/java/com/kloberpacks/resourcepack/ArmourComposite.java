package com.kloberpacks.resourcepack;

import com.kloberpacks.texture.ArmourSlot;

import java.util.List;

/**
 * Builds one equipment sheet out of a base sheet plus cropped armour pieces.
 *
 * <p>Vanilla draws helmet, chestplate and boots from a single sheet per material
 * ({@code textures/entity/equipment/humanoid/<material>.png}) where each piece occupies a fixed region of
 * that sheet. Cropping every chosen piece into a copy of the sheet means per-piece overrides need no JSON
 * changes at all: the generated pack simply replaces the sheet, and ordinary resource-pack priority decides
 * who wins - exactly like any other texture in the pack menu.
 *
 * <p>Appending layers to {@code assets/<ns>/equipment/<material>.json} instead would clobber whatever the
 * enabled pack wrote there, and its {@code texture} field is expanded to
 * {@code textures/entity/equipment/<layer>/<path>.png}, so a full path in the identifier resolves to a
 * doubled directory and renders as the missing-texture pattern.
 *
 * <p>Pure pixel arithmetic on {@code int[]} ARGB so it can be unit tested without a game, and shared by
 * the on-disk writer and the live preview.
 */
public final class ArmourComposite {
	/** One piece of armour to paste, with its pixels already decoded at the source sheet's resolution. */
	public record Layer(ArmourSlot slot, int[] pixels, int width, int height) {
	}

	private ArmourComposite() {
	}

	/**
	 * @param base       the sheet to start from, or {@code null} for an empty (fully transparent) sheet
	 * @param baseWidth  output width, which is always the base sheet's width
	 * @param baseHeight output height
	 * @param layers     pieces to paste, applied in order so later entries win
	 * @return a new array of {@code baseWidth * baseHeight} pixels
	 */
	public static int[] composite(int[] base, int baseWidth, int baseHeight, List<Layer> layers) {
		int[] out = base == null ? new int[baseWidth * baseHeight] : base.clone();
		if (base != null && base.length != baseWidth * baseHeight) {
			return out;
		}
		for (Layer layer : layers) {
			copyRegion(out, baseWidth, baseHeight, layer.pixels(), layer.width(), layer.height(), layer.slot());
		}
		return out;
	}

	/**
	 * Nearest-neighbour copy of one armour region from a source sheet into the output sheet, so a 16x
	 * texture can be pasted onto a 64x sheet and vice versa. Transparent source pixels leave the base
	 * visible, which is what lets a pack that only repaints the helmet keep the rest of the sheet.
	 */
	public static void copyRegion(int[] dst, int dstWidth, int dstHeight, int[] src, int srcWidth,
			int srcHeight, ArmourSlot slot) {
		if (dst == null || src == null || dstWidth <= 0 || dstHeight <= 0 || srcWidth <= 0 || srcHeight <= 0
				|| dst.length < dstWidth * dstHeight || src.length < srcWidth * srcHeight) {
			return;
		}
		ArmourSlot.Rect to = slot.pixelRect(dstWidth, dstHeight);
		ArmourSlot.Rect from = slot.pixelRect(srcWidth, srcHeight);
		int toWidth = Math.max(1, to.x1() - to.x0());
		int toHeight = Math.max(1, to.y1() - to.y0());
		int fromWidth = Math.max(1, from.x1() - from.x0());
		int fromHeight = Math.max(1, from.y1() - from.y0());
		for (int y = to.y0(); y < Math.min(to.y1(), dstHeight); y++) {
			int sourceY = from.y0() + (int) ((long) (y - to.y0()) * fromHeight / toHeight);
			sourceY = Math.min(srcHeight - 1, Math.max(from.y0(), sourceY));
			for (int x = to.x0(); x < Math.min(to.x1(), dstWidth); x++) {
				int sourceX = from.x0() + (int) ((long) (x - to.x0()) * fromWidth / toWidth);
				sourceX = Math.min(srcWidth - 1, Math.max(from.x0(), sourceX));
				int value = src[sourceY * srcWidth + sourceX];
				if ((value >>> 24) != 0) {
					dst[y * dstWidth + x] = value;
				}
			}
		}
	}
}
