package com.kloberpacks.client.util;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Conversions between KloberPacks' ARGB pixel model and the RGBA order {@link NativeImage} uses.
 *
 * <p>Getting this backwards is the classic silent-corruption bug in texture tooling: red and blue swap
 * and alpha turns into a colour channel, so it is centralised here and nowhere else.
 */
public final class PixelBridge {
	private PixelBridge() {
	}

	/** NativeImage {@code 0xRRGGBBAA} to KloberPacks {@code 0xAARRGGBB}. */
	public static int rgbaToArgb(int rgba) {
		int alpha = rgba & 0xFF;
		if (alpha == 0) {
			return 0;
		}
		return (alpha << 24) | ((rgba >>> 8) & 0xFFFFFF);
	}

	/** KloberPacks {@code 0xAARRGGBB} to NativeImage {@code 0xRRGGBBAA}. */
	public static int argbToRgba(int argb) {
		int alpha = (argb >>> 24) & 0xFF;
		if (alpha == 0) {
			return 0;
		}
		return ((argb & 0xFFFFFF) << 8) | alpha;
	}

	public static int[] imageToPixels(NativeImage image) {
		int[] out = new int[image.getWidth() * image.getHeight()];
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				out[y * image.getWidth() + x] = rgbaToArgb(image.getPixel(x, y));
			}
		}
		return out;
	}

	public static void pixelsToImage(int[] pixels, int width, int height, NativeImage image) {
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int index = y * width + x;
				image.setPixel(x, y, argbToRgba(index < pixels.length ? pixels[index] : 0));
			}
		}
	}

	public static NativeImage decode(byte[] png) throws IOException {
		try (InputStream in = new ByteArrayInputStream(png)) {
			return NativeImage.read(in);
		}
	}

	/** Write an ARGB pixel array as a PNG file. */
	public static void writePng(Path file, int[] pixels, int width, int height) throws IOException {
		try (NativeImage image = new NativeImage(width, height, true)) {
			pixelsToImage(pixels, width, height, image);
			Files.createDirectories(file.getParent());
			image.writeToFile(file);
		}
	}

	/**
	 * Decode a PNG into ARGB pixels. Returns {@code null} (never throws) when the bytes are not a
	 * readable image, which is how the browser shows a fallback tile instead of crashing.
	 */
	public static int[] tryDecode(byte[] png, int[] sizeOut) {
		if (png == null || png.length < 8) {
			return null;
		}
		try (NativeImage image = decode(png)) {
			if (sizeOut != null && sizeOut.length >= 2) {
				sizeOut[0] = image.getWidth();
				sizeOut[1] = image.getHeight();
			}
			return imageToPixels(image);
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** True when the header is a PNG signature; used before spending time on a full decode. */
	public static boolean looksLikePng(byte[] bytes) {
		return bytes != null && bytes.length > 8
				&& (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
	}

}
