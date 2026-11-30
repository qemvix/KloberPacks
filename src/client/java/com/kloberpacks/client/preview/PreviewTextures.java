package com.kloberpacks.client.preview;

import com.kloberpacks.client.pack.GeneratedPackManager;
import com.kloberpacks.client.util.PixelBridge;
import com.kloberpacks.resourcepack.ArmourComposite;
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

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Shows not-yet-applied armour choices on the live player model.
 *
 * <p>Armour rows are composed into equipment layers, and those JSON files are only read during a
 * resource reload - which the spec (correctly) forbids doing on every thumbnail click. So the preview
 * takes the other route: it builds the same composite the generated pack will contain and temporarily
 * registers it as the GPU texture for the vanilla sheet it would replace
 * ({@code minecraft:textures/entity/equipment/humanoid/<material>.png}). Nothing is reloaded, nothing
 * else is touched, and closing the screen hands the original texture objects back.
 *
 * <p>Scope is armour only. Item and block textures come from the atlas, so their pending state is shown
 * by the cards and the held-item plate instead, which is honest and reload-free.
 */
public final class PreviewTextures {
	private final Minecraft client;
	private final GeneratedPackManager generated;
	private final Map<Identifier, AbstractTexture> replaced = new HashMap<>();
	private final Set<Identifier> overridden = new LinkedHashSet<>();
	private final Map<String, int[]> decodeCache = new HashMap<>();

	public PreviewTextures(Minecraft client, GeneratedPackManager generated) {
		this.client = client;
		this.generated = generated;
	}

	/**
	 * A resource reload already threw the replaced textures away, so the preview must forget them rather
	 * than re-register stale (possibly closed) objects.
	 */
	public void invalidateOnReload() {
		this.overridden.clear();
		this.replaced.clear();
		this.decodeCache.clear();
	}

	/**
	 * Rebuild every affected sheet composite.
	 *
	 * @param pending  desired texture per armour row, already filtered to the enabled selections
	 * @param materials materials that have a sheet in the stack, e.g. {@code diamond}
	 */
	public void update(Map<ArmourSlot, TextureRef> pending, Set<String> materials) {
		if (pending == null || pending.isEmpty() || materials == null || materials.isEmpty()) {
			restore();
			return;
		}
		this.decodeCache.clear();
		Map<ArmourSlot, TextureRef> bySlot = new EnumMap<>(ArmourSlot.class);
		bySlot.putAll(pending);

		Set<Identifier> wanted = new LinkedHashSet<>();
		for (String material : materials) {
			for (ArmourSlot.LayerType type : ArmourSlot.LayerType.values()) {
				Identifier id = sheetId(material, type);
				if (id == null) {
					continue;
				}
				Map<ArmourSlot, TextureRef> relevant = new EnumMap<>(ArmourSlot.class);
				for (Map.Entry<ArmourSlot, TextureRef> entry : bySlot.entrySet()) {
					if (entry.getKey().layerType() == type) {
						relevant.put(entry.getKey(), entry.getValue());
					}
				}
				if (relevant.isEmpty()) {
					continue;
				}
				wanted.add(id);
				composite(id, relevant);
			}
		}
		for (Identifier id : new LinkedHashSet<>(this.overridden)) {
			if (!wanted.contains(id)) {
				restoreOne(id);
			}
		}
	}

	private void composite(Identifier target, Map<ArmourSlot, TextureRef> relevant) {
		int[] base = decode(TextureRef.stack(target.toString()));
		int[] baseSize = pngSize(this.generated.resolve(TextureRef.stack(target.toString())));
		int width = baseSize[0];
		int height = baseSize[1];
		if (base == null || width <= 0 || height <= 0 || base.length != width * height) {
			return;
		}
		int[] out = base.clone();
		for (Map.Entry<ArmourSlot, TextureRef> entry : relevant.entrySet()) {
			ArmourSlot slot = entry.getKey();
			int[] source = decode(entry.getValue());
			if (source == null) {
				continue;
			}
			int[] sourceSize = pngSize(this.generated.resolve(entry.getValue()));
			if (sourceSize[0] <= 0 || sourceSize[1] <= 0 || source.length != sourceSize[0] * sourceSize[1]) {
				continue;
			}
			ArmourComposite.copyRegion(out, width, height, source, sourceSize[0], sourceSize[1], slot);
		}
		try (NativeImage image = new NativeImage(width, height, true)) {
			PixelBridge.pixelsToImage(out, width, height, image);
			replaceTexture(target, image);
		} catch (Exception e) {
			Log.get().warn("Live armour preview unavailable for {}: {}", target, e.getMessage());
		}
	}

	private int[] decode(TextureRef ref) {
		if (ref == null || ref.isNone()) {
			return null;
		}
		return this.decodeCache.computeIfAbsent(ref.key(), key ->
				PixelBridge.tryDecode(this.generated.resolve(ref), null));
	}

	private static int[] pngSize(byte[] bytes) {
		if (bytes == null || bytes.length < 24) {
			return new int[]{0, 0};
		}
		int width = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16) | ((bytes[18] & 0xFF) << 8)
				| (bytes[19] & 0xFF);
		int height = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16) | ((bytes[22] & 0xFF) << 8)
				| (bytes[23] & 0xFF);
		if (width <= 0 || height <= 0 || width > 4096 || height > 4096) {
			return new int[]{0, 0};
		}
		return new int[]{width, height};
	}

	private void replaceTexture(Identifier id, NativeImage image) {
		TextureManager manager = this.client.getTextureManager();
		AbstractTexture existing = manager.getTexture(id);
		if (existing != null && !this.replaced.containsKey(id)) {
			// Kept, never closed: restoring is then exact and costs no reload.
			this.replaced.put(id, existing);
		}
		SimpleTexture replacement = new SimpleTexture(id);
		manager.register(id, replacement);
		replacement.apply(new TextureContents(image, null));
		this.overridden.add(id);
	}

	public void restore() {
		for (Identifier id : new LinkedHashSet<>(this.overridden)) {
			restoreOne(id);
		}
		this.overridden.clear();
		this.replaced.clear();
		this.decodeCache.clear();
	}

	private void restoreOne(Identifier id) {
		try {
			AbstractTexture original = this.replaced.remove(id);
			if (original != null) {
				this.client.getTextureManager().register(id, original);
			} else {
				this.client.getTextureManager().registerAndLoad(id, new SimpleTexture(id));
			}
		} catch (RuntimeException e) {
			Log.get().warn("Could not restore the original texture for {}", id);
		}
		this.overridden.remove(id);
	}

	private static Identifier sheetId(String material, ArmourSlot.LayerType type) {
		return Identifier.tryParse("minecraft:textures/entity/equipment/" + type.folder() + "/" + material + ".png");
	}
}
