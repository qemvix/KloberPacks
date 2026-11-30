package com.kloberpacks.texture;

import java.util.List;

/**
 * One customisable row of the Texture Customizer.
 *
 * <p>Targets are discovered at runtime rather than hardcoded: the client builds them from the live
 * registries and resource stack and hands them to the planner as plain data.
 *
 * @param id           stable identifier stored in the config, always {@code <category>.<name>}
 * @param category     sidebar category
 * @param label        display name shown in the UI
 * @param detail       secondary line, for example "shared by 3 blocks" or the armour row hint
 * @param texturePaths resource paths this target writes to when overridden (empty for armour, which
 *                     is handled through equipment layer composition instead)
 * @param group        optional sub-grouping used by the browser, e.g. "sword" or "particle"
 */
public record TargetDefinition(String id, TextureCategory category, String label, String detail,
		List<String> texturePaths, String group) {

	public TargetDefinition {
		texturePaths = texturePaths == null ? List.of() : List.copyOf(texturePaths);
		detail = detail == null ? "" : detail;
		group = group == null ? "" : group;
	}

	public boolean isArmour() {
		return this.category == TextureCategory.ARMOUR;
	}

	/** Armour targets map onto a single {@link ArmourSlot}; everything else returns {@code null}. */
	public ArmourSlot armourSlot() {
		if (!isArmour()) {
			return null;
		}
		int dot = this.id.indexOf('.');
		return dot < 0 ? null : ArmourSlot.byId(this.id.substring(dot + 1));
	}

	public static TargetDefinition armour(ArmourSlot slot, List<String> texturePaths) {
		return new TargetDefinition(ArmourSlot.targetId(slot), TextureCategory.ARMOUR, slot.displayName(),
				slot == ArmourSlot.LEGGINGS ? "Own leggings sheet" : "Composed from the shared humanoid sheet",
				texturePaths, slot.id());
	}
}
