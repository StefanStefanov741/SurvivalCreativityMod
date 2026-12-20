package ortero.survivalcreativity.com.client.prefab;

import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.ModKeys;
import ortero.survivalcreativity.com.client.gui.SaveImaginationScreen;
import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.EntityChange;
import ortero.survivalcreativity.com.client.imagination.Imagination;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.imagination.ImaginationStorage;
import ortero.survivalcreativity.com.client.imagination.PlayerMaterials;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/**
 * A prefab being placed in the player's world: its hologram goes where the player goes and turns
 * with them, as if they were the green figure of the sky world, until they set it in place.
 *
 * <p>There it can be filled in like any hologram, or picked up again: then it stays where it is
 * and keeps its place beside the player, as if they carried it. It only becomes one of the
 * world's saved holograms when the player says so.
 */
public final class PrefabPlacement {
	public static final PrefabPlacement INSTANCE = new PrefabPlacement();

	/** Furthest the build's first block can be pushed away, and how far up or down it can go. */
	private static final int REACH = 64;
	/** Degrees past a direction before the build turns; over 45, so it doesn't flicker on a diagonal. */
	private static final float TURN_AT = 50.0F;
	/** Standing on a dirt path or soul sand still counts as standing on a full block. */
	private static final double SUNKEN_FLOOR = 0.2;

	/** Ticks before an empty hand picks the build up after the last item in it was used. */
	private static final int RAN_OUT_PAUSE = 20;

	/** The build for one direction of the player, with positions relative to them. */
	public record Turned(Imagination imagination, List<ImaginationManager.GhostEntity> entities) {
	}

	private final Map<Direction, Turned> turned = new EnumMap<>(Direction.class);
	private @Nullable Prefab prefab;
	private PrefabTransform.@Nullable Bounds bounds;
	private @Nullable ClientLevel level;
	/** The way the player faces, to the nearest side. */
	private Direction facing = Direction.SOUTH;
	private BlockPos origin = BlockPos.ZERO;
	private int standingY;
	/**
	 * Where the build's anchor is from the player, as if they faced south: x to the side, y up
	 * (scrolled height), z ahead (scrolled distance). Turns with the player.
	 */
	private BlockPos offset = BlockPos.ZERO;
	/** How the build is turned from the way the player faces. */
	private Rotation turn = Rotation.NONE;
	/** The click that set the build in place or picked it up shouldn't do anything else. */
	private boolean waitForRelease;

	/** The build where it was set in place, shown as this world's hologram. Null while moving. */
	private @Nullable Imagination placed;
	/** The hologram that was shown before, and is again once the build is gone. */
	private @Nullable Imagination shownBefore;

	private ItemStack lastHeld = ItemStack.EMPTY;
	private int lastSlot;
	private int ranOutPause;

	private PrefabPlacement() {
	}

	/** A prefab is being moved around, or set in place but not saved. */
	public boolean isActive() {
		return prefab != null;
	}

	public boolean isMoving() {
		return prefab != null && placed == null;
	}

	public boolean isPlaced() {
		return prefab != null && placed != null;
	}

	public @Nullable Prefab prefab() {
		return prefab;
	}

	/** Blocks up (or down) from where the build was saved. */
	public int height() {
		return offset.getY();
	}

	/** Blocks from the player to the nearest part of the build; 1 is right in front of them. */
	public int distance() {
		return bounds == null ? 0 : Math.max(0, bounds.rotate(turn).minZ() + offset.getZ());
	}

	/** Where the player stands, plus the scrolled height and distance: added to {@link Turned} positions. */
	public BlockPos origin() {
		return origin;
	}

	// —— Starting and stopping ——

	public void start(Minecraft client, Prefab prefab) {
		LocalPlayer player = client.player;
		if (player == null || client.level == null || Sandbox.INSTANCE.isRunning()) {
			return;
		}
		if (ImaginationManager.INSTANCE.isEditing()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.exit_edit_first"));
			return;
		}
		stop();
		bounds = PrefabTransform.bounds(prefab.contents());
		if (bounds == null) {
			return;
		}
		this.prefab = prefab;
		facing = player.getDirection();
		standingY = floorUnder(player);
		update(client);
		client.gui.setScreen(null);
	}

	/** Puts the prefab away; a hologram that was shown before is visible again. */
	public void stop() {
		boolean wasPlaced = isPlaced();
		Imagination before = shownBefore;
		forget();
		if (wasPlaced) {
			ImaginationManager.INSTANCE.showPreview(Minecraft.getInstance(), before);
		}
	}

	private void forget() {
		prefab = null;
		bounds = null;
		level = null;
		placed = null;
		shownBefore = null;
		turned.clear();
		offset = BlockPos.ZERO;
		turn = Rotation.NONE;
	}

	public void cancel(Minecraft client) {
		if (!isActive()) {
			return;
		}
		stop();
		if (client.player != null) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_place_cancelled"));
		}
	}

	// —— Following the player ——

	/** Null if nothing follows the player. Called every frame, so the build turns the moment the player does. */
	public @Nullable Turned update(Minecraft client) {
		LocalPlayer player = client.player;
		if (!isMoving() || player == null || client.level == null) {
			return null;
		}
		if (level != client.level) {
			// Another dimension: the build comes along, its entities belong to a level.
			turned.clear();
			level = client.level;
		}
		float yaw = player.getYRot();
		if (Math.abs(Mth.wrapDegrees(yaw - facing.toYRot())) > TURN_AT) {
			facing = Direction.fromYRot(yaw);
		}
		int floor = floorUnder(player);
		if (floor < standingY || !isJumping(player)) {
			standingY = floor;
		}
		origin = new BlockPos(player.getBlockX(), standingY, player.getBlockZ())
			.offset(offset.rotate(PrefabTransform.fromSouthTo(facing)));
		return turned.computeIfAbsent(turn.rotate(facing), this::turn);
	}

	private static int floorUnder(LocalPlayer player) {
		return Mth.floor(player.getY() + SUNKEN_FLOOR);
	}

	/** In the air only for a moment; the build shouldn't hop along. */
	private static boolean isJumping(LocalPlayer player) {
		return !player.onGround()
			&& !player.getAbilities().flying
			&& !player.isFallFlying()
			&& !player.isPassenger()
			&& !player.isInWater()
			&& !player.isInLava()
			&& !player.onClimbable();
	}

	private Turned turn(Direction direction) {
		Map<BlockPos, BlockChange> changes = new LinkedHashMap<>();
		Map<UUID, EntityChange> entities = new LinkedHashMap<>();
		BlockState air = Blocks.AIR.defaultBlockState();
		Prefab.Contents contents = PrefabTransform.rotate(prefab.contents(), PrefabTransform.fromSouthTo(direction));
		contents.blocks().forEach((pos, block) ->
			changes.put(pos, BlockChange.place(block.state(), air, block.blockEntity(), null)));
		contents.entities().forEach(tag -> addEntity(entities, tag));
		Imagination imagination = new Imagination(prefab.id(), prefab.name(), prefab.createdAt(), changes, entities);
		return new Turned(imagination, ImaginationManager.createGhostEntities(level, imagination));
	}

	private static void addEntity(Map<UUID, EntityChange> entities, CompoundTag tag) {
		UUID uuid = UUID.randomUUID();
		CompoundTag data = tag.copy();
		data.store("UUID", UUIDUtil.CODEC, uuid);
		entities.put(uuid, EntityChange.place(uuid, data));
	}

	// —— Player actions ——

	/**
	 * Control + scroll moves the build further away or closer, sneak + scroll up or down.
	 * False if the scroll isn't meant for the build.
	 */
	public boolean onScroll(Minecraft client, int wheel) {
		LocalPlayer player = client.player;
		if (!isMoving() || bounds == null || player == null || client.level == null || wheel == 0) {
			return false;
		}
		// Stays within reach and what can be built, but is never moved by that on its own.
		if (client.hasControlDown()) {
			// Closest is right in front of the player, unless it was built around the figure.
			int nearest = bounds.rotate(turn).minZ();
			int distance = offset.getZ();
			int closest = Math.min(distance, Math.min(0, 1 - nearest));
			int furthest = Math.max(distance, Math.max(0, REACH - nearest));
			offset = new BlockPos(offset.getX(), offset.getY(), Math.clamp(distance + wheel, closest, furthest));
		} else if (player.isShiftKeyDown()) {
			int height = offset.getY();
			int lowest = Math.min(height, Math.max(-REACH, client.level.getMinY() - standingY - bounds.minY()));
			int highest = Math.max(height, Math.min(REACH, client.level.getMaxY() - standingY - bounds.maxY()));
			offset = new BlockPos(offset.getX(), Math.clamp(height + wheel, lowest, highest), offset.getZ());
		} else {
			return false;
		}
		update(client);
		return true;
	}

	/** Right click sets the build in place. True if the click was used up by that. */
	public boolean onUse(Minecraft client) {
		if (waitForRelease) {
			return true;
		}
		if (!isMoving()) {
			return false;
		}
		waitForRelease = true;
		setInPlace(client);
		return true;
	}

	/**
	 * Right click with an empty hand, on nothing that reacts to it, makes the build follow the
	 * player again, from where it is now. True if the click was used up by that.
	 */
	public boolean onEmptyHandUse(Minecraft client) {
		LocalPlayer player = client.player;
		if (!isPlaced() || ranOutPause > 0 || player == null || client.level == null
			|| player.isSpectator() || Sandbox.INSTANCE.isRunning()) {
			return false;
		}
		waitForRelease = true;
		placed = null;
		ImaginationManager.INSTANCE.showPreview(client, shownBefore);
		shownBefore = null;
		// Keeps its place and turn beside the player, as it is from where they stand now.
		Direction placedFacing = turn.rotate(facing);
		facing = player.getDirection();
		standingY = floorUnder(player);
		for (Rotation rotation : Rotation.values()) {
			if (rotation.rotate(facing) == placedFacing) {
				turn = rotation;
			}
		}
		BlockPos standing = new BlockPos(player.getBlockX(), standingY, player.getBlockZ());
		offset = origin.subtract(standing).rotate(PrefabTransform.toSouthFrom(facing));
		update(client);
		return true;
	}

	public void tick(Minecraft client) {
		if (waitForRelease && !client.options.keyUse.isDown()) {
			waitForRelease = false;
		}
		if (!isActive() || Sandbox.INSTANCE.isRunning()) {
			return;
		}
		if (client.level == null || client.player == null) {
			stop();
			return;
		}
		if (isPlaced() && ImaginationManager.INSTANCE.preview() != placed) {
			// Another hologram took its place.
			forget();
			return;
		}
		watchHand(client);
	}

	/** Someone still clicking after their last block wants to go on building, not move everything. */
	private void watchHand(Minecraft client) {
		Inventory inventory = client.player.getInventory();
		ItemStack held = inventory.getSelectedItem();
		if (held.isEmpty() && !lastHeld.isEmpty() && inventory.getSelectedSlot() == lastSlot) {
			ranOutPause = RAN_OUT_PAUSE;
		} else if (!held.isEmpty() || inventory.getSelectedSlot() != lastSlot) {
			ranOutPause = 0;
		} else if (ranOutPause > 0 && !client.options.keyUse.isDown()) {
			ranOutPause--;
		}
		lastHeld = held.copy();
		lastSlot = inventory.getSelectedSlot();
	}

	/** Leaves the build where it is now, shown like a hologram of this world. */
	private void setInPlace(Minecraft client) {
		Turned build = update(client);
		LocalPlayer player = client.player;
		ClientLevel world = client.level;
		if (build == null || player == null || world == null || prefab == null) {
			return;
		}
		Map<BlockPos, BlockChange> changes = new LinkedHashMap<>();
		build.imagination().changes().forEach((pos, change) -> {
			BlockPos target = pos.offset(origin);
			BlockState there = world.getBlockState(target);
			changes.put(target, BlockChange.place(
				change.imaginedState(),
				there.isAir() ? Blocks.AIR.defaultBlockState() : there,
				change.imaginedBlockEntity(),
				BlockChange.saveBlockEntity(world.getBlockEntity(target), world.registryAccess())));
		});
		Map<UUID, EntityChange> entities = new LinkedHashMap<>();
		build.imagination().entityChanges().values().forEach(change ->
			addEntity(entities, PrefabTransform.moveEntity(change.data(), origin)));

		Imagination hologram = new Imagination(
			UUID.randomUUID(), prefab.name(), System.currentTimeMillis(), changes, entities).markOnlyEdits();
		// All of it is the player's doing, so the hologram's Blocks list covers all of it.
		hologram.setPlayerEditedPositions(changes.keySet());
		hologram.setPlayerMaterials(PlayerMaterials.fromTouchedPositions(changes.keySet(), hologram));

		shownBefore = ImaginationManager.INSTANCE.preview();
		placed = hologram;
		turned.clear();
		lastHeld = player.getInventory().getSelectedItem().copy();
		lastSlot = player.getInventory().getSelectedSlot();
		ranOutPause = 0;
		ImaginationManager.INSTANCE.showPreview(client, hologram);
		player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_placed",
			prefab.name(), ModKeys.keyName(ModKeys.save, "K")));
	}

	/** Asks for a name and keeps the build, where it was set in place, with this world's holograms. */
	public void requestSave(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || client.level == null || prefab == null) {
			return;
		}
		if (!isPlaced()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_place_first"));
			return;
		}
		Set<String> taken = ImaginationStorage.loadAll(client, client.level).stream()
			.map(hologram -> PrefabStorage.nameKey(hologram.name()))
			.collect(Collectors.toSet());
		Imagination hologram = placed;
		client.gui.setScreen(new SaveImaginationScreen(
			PrefabStorage.uniqueName(prefab.name(), taken), name -> save(client, hologram, name)));
	}

	private void save(Minecraft client, Imagination hologram, String name) {
		if (placed != hologram || prefab == null || client.player == null) {
			return;
		}
		hologram.setName(name.isBlank() ? prefab.name() : name.trim());
		try {
			ImaginationStorage.save(client, hologram);
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to save placed prefab \"{}\"", hologram.name(), e);
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.save_failed"));
			return;
		}
		// From here on it is a hologram like any other, and stays visible.
		forget();
		client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_saved_as_hologram",
			hologram.name(), ModKeys.keyName(ModKeys.openMenu, "H")));
	}
}
