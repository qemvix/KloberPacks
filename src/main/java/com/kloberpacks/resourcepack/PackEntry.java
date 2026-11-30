package com.kloberpacks.resourcepack;

import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.texture.TextureRef;

import java.util.List;

/**
 * A single thing that has to end up in the generated resource pack.
 *
 * <p>Keeping the plan as data (instead of writing files while computing it) is what makes the whole
 * override pipeline unit-testable, lets the UI show "what will change" before applying, and lets the
 * exporter reuse exactly the same description as the on-disk pack.
 */
public sealed interface PackEntry {

	/**
	 * Copy the bytes of {@code source} to {@code archivePath}.
	 *
	 * @param archivePath pack-relative path, e.g. {@code assets/minecraft/textures/item/iron_sword.png}
	 * @param source      where the bytes come from (installed pack, bundled preset, custom texture or
	 *                    the currently enabled stack)
	 */
	record CopyTexture(String archivePath, TextureRef source, boolean withMetadata) implements PackEntry {
	}

	/**
	 * Write a full equipment sheet built from {@code base} plus cropped armour pieces.
	 *
	 * <p>One entry per material and layer group, replacing e.g.
	 * {@code assets/minecraft/textures/entity/equipment/humanoid/diamond.png}. Because the file is the one
	 * vanilla already reads, no {@code equipment/*.json} is touched and the enabled pack's own armour
	 * definitions survive untouched.
	 */
	record SheetComposite(String archivePath, TextureRef base, List<Layer> layers) implements PackEntry {
	}

	/** One armour piece contributing pixels to a {@link SheetComposite}. */
	public record Layer(ArmourSlot slot, TextureRef source) {
	}

	/** A ready-made file, e.g. {@code pack.mcmeta} or a {@code .png.mcmeta} written by the editor. */
	record StaticFile(String archivePath, String content) implements PackEntry {
	}

	/** Pack-relative path, always starting with {@code assets/} or being {@code pack.mcmeta}. */
	String archivePath();
}
