package com.kloberpacks.client.gui;

import com.kloberpacks.client.pack.GeneratedPackManager;
import com.kloberpacks.client.util.PixelBridge;
import com.kloberpacks.editor.ThumbnailBake;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TextureRef;
import com.kloberpacks.util.Log;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decodes texture previews and keeps them as GPU textures.
 *
 * <p>Decoding happens off the render thread (a preset can hold a 512x512 sheet, and a card grid must
 * never stutter), while the upload happens on the render thread when the card actually draws. A preview
 * is stored already resampled for the size and crop it is drawn at - see {@link ThumbnailBake} - because
 * blitting a whole equipment sheet into a small card drops rows of pixels and reads as static.
 *
 * <p>Textures are registered under the {@code kloberpacks} namespace so Minecraft owns their lifecycle
 * like any other texture, and they are released on eviction and on reload.
 */
public final class ThumbnailCache {
	private static final int MAX_DECODED = 320;
	private static final int MAX_UPLOADED = 200;

	private final Minecraft client;
	private final GeneratedPackManager generated;
	/** Decoded source pixels, keyed by texture reference. */
	private final Map<String, Decoded> decoded = new LinkedHashMap<>(64, 0.75f, true);
	/** Uploaded previews, keyed by reference plus crop plus size, because each of those draws differently. */
	private final Map<String, Uploaded> uploaded = new LinkedHashMap<>(64, 0.75f, true);

	public ThumbnailCache(Minecraft client, GeneratedPackManager generated) {
		this.client = client;
		this.generated = generated;
	}

	private static final class Decoded {
		int[] pixels;
		int width;
		int height;
		boolean failed;
		boolean requested;
	}

	private static final class Uploaded {
		Identifier id;
		AbstractTexture texture;
		int width;
		int height;
	}

	/**
	 * A preview baked for the size it will be drawn at, cropped to the armour piece it represents.
	 *
	 * @param crop which armour region to show, or {@code null} for the whole texture
	 * @param sizeOut filled with the pixel size to blit, so the caller can centre it
	 * @return an identifier to blit, or {@code null} while the source is still decoding
	 */
	public Identifier bakedThumbnail(TextureRef ref, ArmourSlot crop, int boxWidth, int boxHeight, int[] sizeOut) {
		Decoded source = decodeState(ref);
		if (source == null || source.pixels == null) {
			return null;
		}
		ThumbnailBake.Region region = crop == null
				? ThumbnailBake.Region.of(source.width, source.height)
				: toRegion(crop.pixelRect(source.width, source.height));
		int[] target = ThumbnailBake.fitInto(region.width(), region.height(), boxWidth, boxHeight);
		String key = ref.key() + "|" + (crop == null ? "-" : crop.id()) + "|" + target[0] + "x" + target[1];

		Uploaded preview = this.uploaded.get(key);
		if (preview == null) {
			if (this.uploaded.size() >= MAX_UPLOADED) {
				evictOldestUploaded();
			}
			preview = upload(ref, source, region, target[0], target[1]);
			if (preview == null) {
				return null;
			}
			this.uploaded.put(key, preview);
		}
		if (sizeOut != null && sizeOut.length >= 2) {
			sizeOut[0] = preview.width;
			sizeOut[1] = preview.height;
		}
		return preview.id;
	}

	/** True when a decode has been asked for and has not come back (or failed) yet. */
	public boolean isDecoding(TextureRef ref) {
		Decoded source = this.decoded.get(ref == null ? "" : ref.key());
		return source != null && source.pixels == null && !source.failed;
	}

	/** Drop everything: GPU textures are invalid after a resource reload. */
	public void clear() {
		for (Uploaded preview : this.uploaded.values()) {
			release(preview);
		}
		this.uploaded.clear();
		this.decoded.clear();
	}

	private ThumbnailBake.Region toRegion(ArmourSlot.Rect rect) {
		return new ThumbnailBake.Region(rect.x0(), rect.y0(), rect.x1(), rect.y1());
	}

	/** @return the decode state for {@code ref}, starting a decode on first sight, or null when unusable */
	private Decoded decodeState(TextureRef ref) {
		if (ref == null || ref.isNone()) {
			return null;
		}
		String key = ref.key();
		Decoded source = this.decoded.get(key);
		if (source == null) {
			if (this.decoded.size() >= MAX_DECODED) {
				evictOldestDecoded(key);
			}
			source = new Decoded();
			this.decoded.put(key, source);
		}
		if (source.pixels == null && !source.failed && !source.requested) {
			requestDecode(ref, source);
		}
		return source;
	}

	private void requestDecode(TextureRef ref, Decoded source) {
		source.requested = true;
		net.minecraft.util.Util.ioPool().execute(() -> {
			int[] size = new int[2];
			int[] pixels = null;
			try {
				pixels = PixelBridge.tryDecode(this.generated.resolve(ref), size);
			} catch (RuntimeException e) {
				Log.get().warn("Could not decode preview for {}: {}", ref.key(), e.getMessage());
			} finally {
				final int[] result = pixels;
				// The render thread owns the cache, so the result is handed back to it.
				this.client.execute(() -> {
					if (result == null) {
						source.failed = true;
					} else {
						source.pixels = result;
						source.width = size[0];
						source.height = size[1];
					}
				});
			}
		});
	}

	private Uploaded upload(TextureRef ref, Decoded source, ThumbnailBake.Region region, int width, int height) {
		int[] pixels = ThumbnailBake.bake(source.pixels, source.width, source.height, region, width, height);
		String hash = Integer.toHexString((ref.key() + region.x0() + ":" + region.y0() + width + "x" + height)
				.hashCode());
		Identifier id = Identifier.withDefaultNamespace("textures/gui/kloberpacks/thumb_" + hash + ".png");
		NativeImage image = new NativeImage(width, height, true);
		try {
			PixelBridge.pixelsToImage(pixels, width, height, image);
			TextureManager manager = this.client.getTextureManager();
			SimpleTexture texture = new SimpleTexture(id);
			manager.register(id, texture);
			// Null metadata means nearest filtering and no clamping: the bake already resampled, and
			// apply() takes ownership of the image.
			texture.apply(new TextureContents(image, null));
			Uploaded preview = new Uploaded();
			preview.id = id;
			preview.texture = texture;
			preview.width = width;
			preview.height = height;
			return preview;
		} catch (RuntimeException e) {
			image.close();
			Log.get().warn("Could not upload preview texture for {}: {}", ref.key(), e.getMessage());
			return null;
		}
	}

	/** Never evict the entry being asked for, or the caller would decode the same texture forever. */
	private void evictOldestDecoded(String keep) {
		List<String> removable = new ArrayList<>();
		for (Map.Entry<String, Decoded> entry : this.decoded.entrySet()) {
			if (!entry.getKey().equals(keep)) {
				removable.add(entry.getKey());
			}
			if (removable.size() >= Math.max(1, this.decoded.size() / 4)) {
				break;
			}
		}
		if (removable.isEmpty() && !this.decoded.isEmpty()) {
			removable.add(this.decoded.keySet().iterator().next());
		}
		for (String key : removable) {
			this.decoded.remove(key);
		}
	}

	private void evictOldestUploaded() {
		List<String> removable = new ArrayList<>();
		for (Map.Entry<String, Uploaded> entry : this.uploaded.entrySet()) {
			removable.add(entry.getKey());
			if (removable.size() >= Math.max(1, this.uploaded.size() / 4)) {
				break;
			}
		}
		for (String key : removable) {
			Uploaded preview = this.uploaded.remove(key);
			if (preview != null) {
				release(preview);
			}
		}
	}

	private void release(Uploaded preview) {
		if (preview == null || preview.id == null) {
			return;
		}
		try {
			this.client.getTextureManager().release(preview.id);
		} catch (RuntimeException e) {
			Log.get().debug("Could not release preview texture {}: {}", preview.id, e.getMessage());
		}
		preview.texture = null;
	}

}
