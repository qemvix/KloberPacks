package com.kloberpacks.texture;

import java.util.Locale;
import java.util.Objects;

/**
 * A reference to a texture KloberPacks can use as an override source.
 *
 * <p>The four kinds exist because a texture can come from four different places, and the generated
 * resource pack has to know where to read the bytes from:
 *
 * <ul>
 *   <li>{@link #STACK} - whatever the currently enabled resource-pack stack resolves for that path.
 *       Used for "vanilla as it looks right now" style choices.</li>
 *   <li>{@link #PACK} - a specific installed resource pack, addressed by its pack id. This lets a
 *       player pick a texture out of a pack they have installed but have not enabled.</li>
 *   <li>{@link #PRESET} - a preset archive bundled with (or added to) KloberPacks.</li>
 *   <li>{@link #CUSTOM} - a texture the player drew in the pixel editor. Those already live inside
 *       the generated pack, so they need no copying at all.</li>
 * </ul>
 *
 * <p>Instances are serialised to a single string with {@link #key()} and read back with
 * {@link #parse(String)}; unknown or malformed input becomes {@link #none()} rather than an
 * exception, because config files are user-editable.
 */
public record TextureRef(Kind kind, String source, String path) {
	public static final String NONE_KEY = "none";

	public enum Kind {
		STACK("stack"),
		PACK("pack"),
		PRESET("preset"),
		CUSTOM("custom");

		private final String prefix;

		Kind(String prefix) {
			this.prefix = prefix;
		}

		public String prefix() {
			return this.prefix;
		}

		public static Kind fromPrefix(String value) {
			for (Kind kind : values()) {
				if (kind.prefix.equals(value)) {
					return kind;
				}
			}
			return null;
		}
	}

	public TextureRef {
		Objects.requireNonNull(kind, "kind");
		path = path == null ? "" : path;
		source = source == null ? "" : source;
	}

	public static TextureRef stack(String path) {
		return new TextureRef(Kind.STACK, "", path);
	}

	public static TextureRef pack(String packId, String path) {
		return new TextureRef(Kind.PACK, packId, path);
	}

	public static TextureRef preset(String presetId, String path) {
		return new TextureRef(Kind.PRESET, presetId, path);
	}

	public static TextureRef custom(String path) {
		return new TextureRef(Kind.CUSTOM, "", path);
	}

	public static TextureRef none() {
		return stack("");
	}

	public boolean isNone() {
		return path.isEmpty();
	}

	/** True when the reference points at a texture the player drew themselves. */
	public boolean isCustom() {
		return kind == Kind.CUSTOM;
	}

	/**
	 * Stable, human-editable serialisation. Preset and pack sources are separated from the path with
	 * {@code #} because identifiers legitimately contain {@code :} and {@code /}.
	 */
	public String key() {
		if (isNone()) {
			return NONE_KEY;
		}
		return switch (kind) {
			case STACK, CUSTOM -> kind.prefix() + ":" + path;
			case PACK, PRESET -> kind.prefix() + ":" + source + "#" + path;
		};
	}

	public static TextureRef parse(String raw) {
		if (raw == null || raw.isBlank() || NONE_KEY.equals(raw.trim())) {
			return none();
		}
		String value = raw.trim();
		int colon = value.indexOf(':');
		if (colon <= 0) {
			return none();
		}
		Kind kind = Kind.fromPrefix(value.substring(0, colon).toLowerCase(Locale.ROOT));
		if (kind == null) {
			return none();
		}
		String rest = value.substring(colon + 1);
		if (kind == Kind.PACK || kind == Kind.PRESET) {
			int hash = rest.indexOf('#');
			if (hash <= 0 || hash == rest.length() - 1) {
				return none();
			}
			return new TextureRef(kind, rest.substring(0, hash), rest.substring(hash + 1));
		}
		return new TextureRef(kind, "", rest);
	}

	/**
	 * Display label for the texture browser: the file name without its directory, plus a short origin
	 * hint so two identically named textures from different packs can be told apart.
	 */
	public String fileName() {
		int slash = path.lastIndexOf('/');
		return slash < 0 ? path : path.substring(slash + 1);
	}

	@Override
	public String toString() {
		return key();
	}
}
