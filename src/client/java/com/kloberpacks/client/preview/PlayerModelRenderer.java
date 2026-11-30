package com.kloberpacks.client.preview;

import com.kloberpacks.client.gui.Draw;
import com.kloberpacks.client.gui.Theme;
import com.kloberpacks.texture.ArmourSlot;
import com.kloberpacks.util.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.Map;

/**
 * Renders the real player model into the customiser's preview panel.
 *
 * <p>This is not a screenshot or a pre-rendered doll: it extracts a live render state from the
 * player's own entity through the normal renderer and submits it with the same retained-mode call
 * vanilla uses for the inventory screen, so skin, capes, elytra, slim arms and any installed skin
 * layers all behave exactly as they do in game.
 *
 * <p>Two things are added on top:
 * <ul>
 *   <li>drag rotation, by writing the yaw/pitch into the render state rather than the entity, so the
 *       real player never turns around;</li>
 *   <li>preview armour, so the four rows are visible even when the player is not wearing a set. The
 *       stacks are only ever placed on the copied render state.</li>
 * </ul>
 */
public final class PlayerModelRenderer {
	/** Vanilla armour sets the preview can stand in for, in the order shown in the UI. */
	public static final Map<String, PreviewSet> PREVIEW_SETS = previewSets();

	public record PreviewSet(String label, Item helmet, Item chestplate, Item leggings, Item boots) {
	}

	private static Map<String, PreviewSet> previewSets() {
		Map<String, PreviewSet> sets = new java.util.LinkedHashMap<>();
		sets.put("diamond", new PreviewSet("Diamond", Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE,
				Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS));
		sets.put("netherite", new PreviewSet("Netherite", Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE,
				Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS));
		sets.put("iron", new PreviewSet("Iron", Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS,
				Items.IRON_BOOTS));
		sets.put("gold", new PreviewSet("Gold", Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE,
				Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS));
		sets.put("chainmail", new PreviewSet("Chainmail", Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE,
				Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS));
		sets.put("leather", new PreviewSet("Leather", Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE,
				Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS));
		sets.put("none", new PreviewSet("No armour", null, null, null, null));
		return sets;
	}

	private final Minecraft client;
	private float yawDegrees = 22.0f;
	private float pitchDegrees = 0.0f;
	private String previewSet = "diamond";
	private final Map<ArmourSlot, Boolean> slotVisibility = new EnumMap<>(ArmourSlot.class);

	public PlayerModelRenderer(Minecraft client) {
		this.client = client;
		for (ArmourSlot slot : ArmourSlot.values()) {
			this.slotVisibility.put(slot, true);
		}
	}

	public void setPreviewSet(String id) {
		if (PREVIEW_SETS.containsKey(id)) {
			this.previewSet = id;
		}
	}

	public String previewSet() {
		return this.previewSet;
	}

	public void setSlotVisible(ArmourSlot slot, boolean visible) {
		this.slotVisibility.put(slot, visible);
	}

	public void dragBy(double deltaX, double deltaY) {
		// ~0.4 degrees per GUI pixel: a full sweep across the panel turns the doll about half a turn.
		this.yawDegrees = (this.yawDegrees + (float) (deltaX * 0.4)) % 360.0f;
		this.pitchDegrees = clamp(this.pitchDegrees + (float) (deltaY * 0.25), -45.0f, 45.0f);
	}

	public void resetView() {
		this.yawDegrees = 22.0f;
		this.pitchDegrees = 0.0f;
	}

	/**
	 * Draw the doll into the given box.
	 *
	 * @return false when there is no player to render (title screen), in which case the caller draws the
	 *         placeholder
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public boolean extract(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
		Player player = this.client.player;
		if (player == null || this.client.level == null) {
			return false;
		}
		try {
			EntityRenderer renderer = (EntityRenderer) this.client.getEntityRenderDispatcher().getRenderer(player);
			EntityRenderState state = renderer.createRenderState(player, this.client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
			if (state == null) {
				return false;
			}
			state.shadowPieces.clear();
			state.outlineColor = EntityRenderState.NO_OUTLINE;
			state.nameTag = null;
			state.scoreText = null;

			if (state instanceof LivingEntityRenderState living) {
				living.bodyRot = this.yawDegrees;
				living.yRot = this.yawDegrees;
				living.xRot = this.pitchDegrees;
			}
			applyPreviewArmour(state);

			int width = Math.max(1, x1 - x0);
			int height = Math.max(1, y1 - y0);
			// scale is pixels per world unit, so a 1.8 tall player needs roughly height / 1.9 of it. The
			// horizontal allowance is wider than the hitbox because rotated shoulders reach past it.
			float scale = Math.min(width / (state.boundingBoxWidth * 2.4f),
					height / (state.boundingBoxHeight * 1.08f));
			scale = Math.max(6.0f, Math.min(320.0f, scale));
			Vector3f offset = new Vector3f(0.0f, state.boundingBoxHeight / 2.0f - 0.2f, 0.0f);
			Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
			Quaternionf camera = new Quaternionf().rotateX(this.pitchDegrees * ((float) Math.PI / 180.0f));
			graphics.entity(state, scale, offset, rotation, camera, x0, y0, x1, y1);
			return true;
		} catch (RuntimeException | StackOverflowError e) {
			// A preview must never take the game down with it.
			Log.get().warn("Player preview could not be rendered: {}", e.toString());
			return false;
		}
	}

	/**
	 * Fill empty equipment slots on the copied render state only. The player's real inventory is never
	 * touched, so this cannot affect what a server sees or what another screen renders.
	 */
	private void applyPreviewArmour(EntityRenderState state) {
		if (!(state instanceof HumanoidRenderState humanoid)) {
			return;
		}
		PreviewSet set = PREVIEW_SETS.get(this.previewSet);
		if (set == null) {
			return;
		}
		if (Boolean.TRUE.equals(this.slotVisibility.get(ArmourSlot.HELMET)) && isEmpty(humanoid.headEquipment)) {
			humanoid.headEquipment = stack(set.helmet());
		}
		if (Boolean.TRUE.equals(this.slotVisibility.get(ArmourSlot.CHESTPLATE)) && isEmpty(humanoid.chestEquipment)) {
			humanoid.chestEquipment = stack(set.chestplate());
		}
		if (Boolean.TRUE.equals(this.slotVisibility.get(ArmourSlot.LEGGINGS)) && isEmpty(humanoid.legsEquipment)) {
			humanoid.legsEquipment = stack(set.leggings());
		}
		if (Boolean.TRUE.equals(this.slotVisibility.get(ArmourSlot.BOOTS)) && isEmpty(humanoid.feetEquipment)) {
			humanoid.feetEquipment = stack(set.boots());
		}
	}

	private static boolean isEmpty(ItemStack stack) {
		return stack == null || stack.isEmpty();
	}

	private static ItemStack stack(Item item) {
		return item == null ? ItemStack.EMPTY : new ItemStack(item);
	}

	/** Placeholder for the title screen: the player's own skin face, or a neutral marker. */
	public void extractPlaceholder(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
		int centerX = (x0 + x1) / 2;
		int centerY = (y0 + y1) / 2;
		int size = Math.min(64, Math.min(x1 - x0, y1 - y0) - 12);
		Identifier skin = skinLocation();
		if (skin != null) {
			// Upper-left 8x8 of the classic skin layout is the face.
			graphics.blit(skin, centerX - size / 2, centerY - size / 2, size, size,
					0.0f, 0.0f, 0.0625f, 0.0625f);
			Draw.roundedOutline(graphics, centerX - size / 2, centerY - size / 2, size, size, 2, Theme.BORDER);
		} else {
			Draw.roundedRect(graphics, centerX - size / 2, centerY - size / 2, size, size, 6, Theme.PANEL_DEEP);
			Draw.roundedOutline(graphics, centerX - size / 2, centerY - size / 2, size, size, 6, Theme.BORDER);
		}
		Draw.centeredText(graphics, this.client.font,
				net.minecraft.network.chat.Component.translatable("kloberpacks.preview.join_world"), centerX, y1 - 14,
				Theme.TEXT_DISABLED);
	}

	private Identifier skinLocation() {
		try {
			if (this.client.player instanceof net.minecraft.client.player.AbstractClientPlayer acp) {
				return acp.getSkin().body().texturePath();
			}
			if (this.client.player != null) {
				return net.minecraft.client.resources.DefaultPlayerSkin.get(this.client.player.getUUID())
						.body().texturePath();
			}
			return net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin().body().texturePath();
		} catch (RuntimeException e) {
			Log.get().debug("Skin location unavailable: {}", e.getMessage());
			return null;
		}
	}

	private static float clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}
}
