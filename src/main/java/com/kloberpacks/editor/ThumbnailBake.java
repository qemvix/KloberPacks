package com.kloberpacks.editor;

/**
 * Turns a texture into a small preview without destroying it.
 *
 * <p>Blitting a 64x32 armour sheet straight into a 38 pixel card with nearest filtering drops whole rows
 * and columns, which reads as noise - and an armour card showed the entire sheet rather than the piece it
 * stands for. This class crops to the region the card represents, then resamples: block duplication when
 * the preview grows (pixel art stays crisp), area averaging when it shrinks (no dropped pixels).
 *
 * <p>Pure ARGB {@code int[]} arithmetic so it can be tested without a game.
 */
public final class ThumbnailBake {
	/** A rectangle inside a source image, in pixels, with the usual exclusive end coordinates. */
	public record Region(int x0, int y0, int x1, int y1) {
		public static Region of(int width, int height) {
			return new Region(0, 0, width, height);
		}

		public int width() {
			return Math.max(1, this.x1 - this.x0);
		}

		public int height() {
			return Math.max(1, this.y1 - this.y0);
		}
	}

	private ThumbnailBake() {
	}

	/**
	 * Largest size that fits the box while keeping the region's aspect ratio.
	 *
	 * @return {@code {width, height}}, always at least 1x1 and never larger than the box
	 */
	public static int[] fitInto(int regionWidth, int regionHeight, int boxWidth, int boxHeight) {
		if (regionWidth <= 0 || regionHeight <= 0 || boxWidth <= 0 || boxHeight <= 0) {
			return new int[]{Math.max(1, boxWidth), Math.max(1, boxHeight)};
		}
		int width = boxWidth;
		int height = Math.max(1, (int) Math.round((double) boxWidth * regionHeight / regionWidth));
		if (height > boxHeight) {
			height = boxHeight;
			width = Math.max(1, (int) Math.round((double) boxHeight * regionWidth / regionHeight));
		}
		return new int[]{Math.min(width, boxWidth), Math.min(height, boxHeight)};
	}

	/**
	 * Resample a region of {@code source} into {@code targetWidth x targetHeight} pixels.
	 *
	 * @param source       ARGB pixels of the full sheet
	 * @param sourceWidth  sheet width in pixels
	 * @param sourceHeight sheet height in pixels
	 * @param region       the part of the sheet the preview should show
	 * @return a new array of {@code targetWidth * targetHeight} pixels
	 */
	public static int[] bake(int[] source, int sourceWidth, int sourceHeight, Region region, int targetWidth,
			int targetHeight) {
		int[] out = new int[Math.max(1, targetWidth * targetHeight)];
		if (source == null || sourceWidth <= 0 || sourceHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) {
			return out;
		}
		int x0 = clamp(region.x0(), 0, sourceWidth - 1);
		int y0 = clamp(region.y0(), 0, sourceHeight - 1);
		int x1 = clamp(region.x1(), x0 + 1, sourceWidth);
		int y1 = clamp(region.y1(), y0 + 1, sourceHeight);
		int regionWidth = x1 - x0;
		int regionHeight = y1 - y0;

		if (targetWidth >= regionWidth && targetHeight >= regionHeight) {
			nearest(source, sourceWidth, x0, y0, regionWidth, regionHeight, out, targetWidth, targetHeight);
		} else {
			areaAverage(source, sourceWidth, x0, y0, regionWidth, regionHeight, out, targetWidth, targetHeight);
		}
		return out;
	}

	/** Block scaling: each target pixel maps to exactly one source pixel, so 16x16 art stays sharp. */
	private static void nearest(int[] source, int sourceWidth, int x0, int y0, int regionWidth, int regionHeight,
			int[] out, int targetWidth, int targetHeight) {
		for (int y = 0; y < targetHeight; y++) {
			int sourceY = y0 + (int) ((long) y * regionHeight / targetHeight);
			sourceY = Math.min(y0 + regionHeight - 1, sourceY);
			for (int x = 0; x < targetWidth; x++) {
				int sourceX = x0 + (int) ((long) x * regionWidth / targetWidth);
				sourceX = Math.min(x0 + regionWidth - 1, sourceX);
				out[y * targetWidth + x] = source[sourceY * sourceWidth + sourceX];
			}
		}
	}

	/**
	 * Box filtering over the source footprint of each target pixel. Premultiplied so transparent pixels do
	 * not brighten the edges of a sprite the way a plain channel average would.
	 */
	private static void areaAverage(int[] source, int sourceWidth, int x0, int y0, int regionWidth,
			int regionHeight, int[] out, int targetWidth, int targetHeight) {
		for (int y = 0; y < targetHeight; y++) {
			int top = y0 + (int) ((long) y * regionHeight / targetHeight);
			int bottom = y0 + (int) Math.ceil((long) (y + 1) * regionHeight / targetHeight);
			bottom = Math.max(top + 1, Math.min(y0 + regionHeight, bottom));
			for (int x = 0; x < targetWidth; x++) {
				int left = x0 + (int) ((long) x * regionWidth / targetWidth);
				int right = x0 + (int) Math.ceil((long) (x + 1) * regionWidth / targetWidth);
				right = Math.max(left + 1, Math.min(x0 + regionWidth, right));
				out[y * targetWidth + x] = average(source, sourceWidth, left, right, top, bottom);
			}
		}
	}

	private static int average(int[] source, int sourceWidth, int left, int right, int top, int bottom) {
		long r = 0;
		long g = 0;
		long b = 0;
		long a = 0;
		int count = 0;
		for (int y = top; y < bottom; y++) {
			int row = y * sourceWidth;
			for (int x = left; x < right; x++) {
				int pixel = source[row + x];
				int alpha = (pixel >>> 24) & 0xFF;
				// Premultiply so a transparent pixel does not pull the colour toward black.
				r += ((pixel >> 16) & 0xFF) * alpha;
				g += ((pixel >> 8) & 0xFF) * alpha;
				b += (pixel & 0xFF) * alpha;
				a += alpha;
				count++;
			}
		}
		if (a == 0 || count == 0) {
			return 0;
		}
		// Divide back out of premultiplied space.
		return (int) Math.min(255L, a / count) << 24
				| (int) Math.min(255L, r / a) << 16
				| (int) Math.min(255L, g / a) << 8
				| (int) Math.min(255L, b / a);
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
