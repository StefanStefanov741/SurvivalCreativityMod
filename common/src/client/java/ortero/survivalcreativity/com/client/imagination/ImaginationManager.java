package ortero.survivalcreativity.com.client.imagination;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.gui.ExitImaginationScreen;
import ortero.survivalcreativity.com.client.gui.ImaginationListScreen;
import ortero.survivalcreativity.com.client.gui.SaveImaginationScreen;
import ortero.survivalcreativity.com.client.prefab.PrefabPlacement;
import ortero.survivalcreativity.com.client.prefab.PrefabSession;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;

/**
 * Imagination sessions:
 * <ul>
 *   <li><b>Singleplayer</b> — real Creative on the integrated server; snapshot restores the world.</li>
 *   <li><b>Multiplayer</b> — the same, but in a private copy of the surroundings
 *       ({@link SurroundingsWorld}) opened through {@link Sandbox}. The player stays connected,
 *       their body waits where it is, and the copy is thrown away on exit.</li>
 * </ul>
 * Either way the world being edited belongs to {@link Minecraft#getSingleplayerServer()}.
 */
public final class ImaginationManager {
	public static final ImaginationManager INSTANCE = new ImaginationManager();

	private static final AtomicInteger GHOST_ENTITY_IDS = new AtomicInteger(-2_000_000);

	private ImaginationMode mode = ImaginationMode.IDLE;
	private Imagination working;
	private Imagination preview;
	private final Set<BlockPos> suppressedPreview = new HashSet<>();
	private List<GhostEntity> ghostEntities = List.of();
	private WorldSnapshot sessionSnapshot;
	/** True when editing a private copy of a server's world rather than the player's own save. */
	private boolean privateCopy;
	private @Nullable PrivateCopyOwner privateCopyOwner;
	/** Every block touched while editing — used to revert the player's own save on disconnect. */
	private final Set<BlockPos> sessionDirty = ConcurrentHashMap.newKeySet();
	/** Positions the local player personally placed or broke (for Blocks material list). */
	private final Set<BlockPos> playerTouchedBlocks = ConcurrentHashMap.newKeySet();
	/**
	 * Kept after session clear so {@link #ensureWorldRevertedBeforeSave} can strip
	 * imagination blocks on the server thread right before disk write.
	 */
	private boolean quitGuardActive;
	private WorldSnapshot quitGuardSnapshot;
	private Set<BlockPos> quitGuardDirty = Set.of();
	private UUID quitGuardPlayer;
	private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> quitGuardDimension;
	private boolean restoringWorld;
	private GameType previousGameType = GameType.SURVIVAL;
	private ItemStack[] inventorySnapshot = new ItemStack[0];
	private int selectedSlotSnapshot;
	private Vec3 bodyPosition;
	private float bodyYRot;
	private float bodyXRot;

	private ImaginationManager() {
	}

	/** Cached hologram entities — built once when preview starts (not every frame). */
	public record GhostEntity(Entity entity, boolean placement) {
	}

	public List<GhostEntity> ghostEntities() {
		return ghostEntities;
	}

	public ImaginationMode mode() {
		return mode;
	}

	public boolean isEditing() {
		return mode == ImaginationMode.EDITING;
	}

	/** Active edit snapshot, or null when not editing. */
	public @Nullable WorldSnapshot sessionSnapshot() {
		return sessionSnapshot;
	}

	/** Editing a private copy of a server's world: nothing here needs undoing afterwards. */
	public boolean isPrivateCopy() {
		return isEditing() && privateCopy;
	}

	/**
	 * Imagining in the real world (singleplayer) after leaving survival or adventure mode for it:
	 * the player's health and hunger still count for when they're back, so they stay in view.
	 */
	public boolean showsSurvivalCondition() {
		return isEditing() && !privateCopy && previousGameType != null && previousGameType.isSurvival();
	}

	public boolean isPreviewing() {
		return mode == ImaginationMode.PREVIEWING;
	}

	public Imagination preview() {
		return preview;
	}

	public Imagination working() {
		return working;
	}

	public boolean isSuppressed(BlockPos pos) {
		return suppressedPreview.contains(pos);
	}

	public void toggleEdit(Minecraft client) {
		if (client.player == null || client.level == null || client.gameMode == null) {
			return;
		}
		if (mode == ImaginationMode.EDITING) {
			requestExitEdit(client);
		} else {
			enterEdit(client);
		}
	}

	/**
	 * Leave edit mode. If there are unsaved changes, ask Save / Discard / Keep editing.
	 */
	public void requestExitEdit(Minecraft client) {
		if (!isEditing() || client.player == null) {
			return;
		}
		Imagination diff = buildDiff(client);
		if (diff == null || diff.isEmpty()) {
			exitEdit(client, false);
			return;
		}
		client.gui.setScreen(new ExitImaginationScreen(
			() -> requestSave(client),
			() -> exitEdit(client, false)
		));
	}

	public void enterEdit(Minecraft client) {
		enterEdit(client, Imagination.create("Untitled Imagination"), false);
	}

	public void enterEdit(Minecraft client, Imagination source) {
		if (source == null) {
			return;
		}
		enterEdit(client, source.copyForEdit(), true);
	}

	private void enterEdit(Minecraft client, Imagination session, boolean existing) {
		if (client.player == null || client.gameMode == null || !(client.level instanceof ClientLevel level)) {
			return;
		}
		if (mode == ImaginationMode.EDITING) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.exit_edit_first"));
			return;
		}
		if (PrefabSession.INSTANCE.isActive()) {
			PrefabSession.INSTANCE.showBusyHint(client);
			return;
		}
		if (Sandbox.INSTANCE.isRunning()) {
			return;
		}
		PrefabPlacement.INSTANCE.stop();
		if (mode == ImaginationMode.PREVIEWING) {
			clearPreview(client, false);
		}
		if (client.getSingleplayerServer() == null) {
			openPrivateCopy(client, level, session, existing);
		} else {
			beginEdit(client, session, existing, false);
		}
	}

	/** On a server: continue in {@link #beginEdit} once the player is inside their private copy. */
	private void openPrivateCopy(Minecraft client, ClientLevel level, Imagination session, boolean existing) {
		LocalPlayer player = client.player;
		if (player.isDeadOrDying() || player.isSleeping()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.edit_cannot_start"));
			return;
		}
		boolean opened = Sandbox.INSTANCE.open(
			client,
			SurroundingsWorld.copy(level, player),
			new PrivateCopyOwner(session, existing),
			Component.translatable("screen.survivalcreativitymod.edit_preparing"));
		if (!opened) {
			client.gui.setScreen(null);
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.edit_start_failed"));
		}
	}

	private final class PrivateCopyOwner implements Sandbox.Owner {
		private final Imagination session;
		private final boolean existing;
		private boolean saved;
		private @Nullable String keptAs;
		private volatile @Nullable Imagination rescued;

		private PrivateCopyOwner(Imagination session, boolean existing) {
			this.session = session;
			this.existing = existing;
		}

		@Override
		public void onEntered(Minecraft client, SandboxServer server) {
			beginEdit(client, session, existing, true);
			if (!isEditing()) {
				Sandbox.INSTANCE.end(client, Sandbox.EndReason.FAILED);
				return;
			}
			privateCopyOwner = this;
			server.setRescue(() -> rescued = createEditDiff(server.overworld()));
		}

		@Override
		public void onLeaving(Minecraft client, SandboxServer server, Sandbox.EndReason reason) {
			if (reason != Sandbox.EndReason.LEFT && isEditing()) {
				Imagination diff = rescued != null ? rescued : buildDiff(client);
				keptAs = keepInterrupted(client, diff);
			}
		}

		@Override
		public void onEnded(Minecraft client, Sandbox.EndReason reason, boolean entered) {
			boolean wasEditing = isEditing();
			privateCopyOwner = null;
			ImaginationWorldControls.INSTANCE.forgetSession();
			clearSessionState();
			LocalPlayer player = client.player;
			if (player == null) {
				return;
			}
			switch (reason) {
				case LEFT -> {
					if (wasEditing) {
						player.sendOverlayMessage(Component.translatable(saved
							? "message.survivalcreativitymod.load_hint"
							: "message.survivalcreativitymod.edit_exit_remote"));
					}
				}
				case DISCONNECT -> {
				}
				case WORLD_CHANGE -> notifyInterrupted(player, "message.survivalcreativitymod.edit_world_changed");
				case DEATH -> notifyInterrupted(player, "message.survivalcreativitymod.edit_died");
				case FAILED -> {
					if (wasEditing) {
						notifyInterrupted(player, "message.survivalcreativitymod.edit_crashed");
					} else {
						player.sendOverlayMessage(
							Component.translatable("message.survivalcreativitymod.edit_start_failed"));
					}
				}
			}
		}

		private void notifyInterrupted(LocalPlayer player, String key) {
			player.sendSystemMessage(Component.translatable(key));
			if (keptAs != null) {
				player.sendSystemMessage(Component.translatable("message.survivalcreativitymod.edit_kept", keptAs));
			}
		}
	}

	/**
	 * Starts editing the world of the current {@link Minecraft#getSingleplayerServer()}: the
	 * player's own save, or a private copy they have just arrived in.
	 */
	private void beginEdit(Minecraft client, Imagination session, boolean existing, boolean inPrivateCopy) {
		MinecraftServer server = client.getSingleplayerServer();
		if (server == null || client.player == null || client.gameMode == null) {
			return;
		}
		EditTracker.INSTANCE.begin();
		sessionDirty.clear();
		playerTouchedBlocks.clear();
		if (existing && session.playerEditedPositions() != null) {
			playerTouchedBlocks.addAll(session.playerEditedPositions());
		}
		restoringWorld = false;
		privateCopy = inPrivateCopy;
		working = session;
		previousGameType = client.gameMode.getPlayerMode();
		snapshotInventory(client.player);
		snapshotBody(client.player);

		UUID uuid = client.player.getUUID();
		Vec3 center = client.player.position();
		WorldSnapshot[] holder = new WorldSnapshot[1];
		server.executeBlocking(() -> {
			var serverPlayer = server.getPlayerList().getPlayer(uuid);
			if (serverPlayer != null) {
				holder[0] = WorldSnapshot.capture(
					serverPlayer.level(),
					center,
					WorldSnapshot.DEFAULT_RADIUS,
					uuid
				);
			}
		});
		sessionSnapshot = holder[0];
		if (sessionSnapshot == null) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.save_failed"));
			clearSessionState();
			return;
		}

		if (!privateCopy) {
			ImaginationRecovery.write(
				client,
				uuid,
				previousGameType,
				copyInventorySnapshot(),
				selectedSlotSnapshot,
				bodyPosition,
				bodyYRot,
				bodyXRot
			);
		}

		client.gui.setScreen(null);
		setCreativeMode(client, true);

		mode = ImaginationMode.EDITING;
		if (existing && !session.isEmpty()) {
			applyImaginationToWorld(client, session);
		}

		ImaginationWorldControls.INSTANCE.beginSession(client);
		if (existing) {
			client.player.sendOverlayMessage(
				Component.translatable(
					privateCopy
						? "message.survivalcreativitymod.edit_existing_remote"
						: "message.survivalcreativitymod.edit_existing",
					session.name()));
		} else {
			client.player.sendOverlayMessage(Component.translatable(
				privateCopy
					? "message.survivalcreativitymod.edit_enter_remote"
					: "message.survivalcreativitymod.edit_enter"));
		}
	}

	public void requestSave(Minecraft client) {
		if (!isEditing() || working == null || client.player == null || sessionSnapshot == null) {
			return;
		}
		Imagination diff = buildDiff(client);
		if (diff == null || diff.isEmpty()) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.empty"));
			return;
		}
		working = diff;
		client.gui.setScreen(new SaveImaginationScreen(working.name(), this::confirmSave));
	}

	private void confirmSave(String name) {
		Minecraft client = Minecraft.getInstance();
		if (!isEditing() || working == null || client.player == null) {
			return;
		}
		Imagination diff = buildDiff(client);
		if (diff == null) {
			return;
		}
		diff.setName(name == null || name.isBlank() ? "Untitled Imagination" : name.trim());
		working = diff;
		try {
			ImaginationStorage.save(client, working);
			client.player.sendOverlayMessage(
				Component.translatable("message.survivalcreativitymod.saved", working.name()));
			exitEdit(client, true);
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to save imagination", e);
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.save_failed"));
		}
	}

	private @Nullable Imagination buildDiff(Minecraft client) {
		if (sessionSnapshot == null || working == null || client.level == null) {
			return null;
		}
		MinecraftServer server = client.getSingleplayerServer();
		if (server == null || client.player == null) {
			return null;
		}
		UUID uuid = client.player.getUUID();
		Imagination[] holder = new Imagination[1];
		server.executeBlocking(() -> {
			var serverPlayer = server.getPlayerList().getPlayer(uuid);
			if (serverPlayer == null) {
				return;
			}
			holder[0] = createEditDiff(serverPlayer.level());
		});
		Imagination diff = holder[0];
		if (diff != null) {
			attachPlayerMaterials(diff);
		}
		return diff;
	}

	/** Server thread. What the player changed, without what the world did by itself meanwhile. */
	private @Nullable Imagination createEditDiff(Level level) {
		WorldSnapshot snapshot = sessionSnapshot;
		Imagination session = working;
		if (snapshot == null || session == null) {
			return null;
		}
		return onlyEdits(snapshot.createDiff(level, session.name(), session.id(), session.createdAt()), session);
	}

	private Imagination onlyEdits(Imagination diff, Imagination session) {
		Map<BlockPos, BlockChange> edits = new LinkedHashMap<>(diff.changes());
		edits.entrySet().removeIf(entry -> {
			BlockPos pos = entry.getKey();
			BlockChange change = entry.getValue();
			if (session.changes().containsKey(pos)) {
				return false;
			}
			boolean onlyContents = change.placement() && change.imaginedState().equals(change.originalState());
			return HologramCleanup.isLeafBookkeeping(change)
				|| !EditTracker.INSTANCE.isEdited(pos) && !(onlyContents && isTouchedByPlayer(pos));
		});
		return new Imagination(diff.id(), diff.name(), diff.createdAt(), edits, diff.entityChanges()).markOnlyEdits();
	}

	/** Includes neighbours: the other half of a double chest changes along with the clicked one. */
	private boolean isTouchedByPlayer(BlockPos pos) {
		if (playerTouchedBlocks.contains(pos)) {
			return true;
		}
		for (Direction direction : Direction.values()) {
			if (playerTouchedBlocks.contains(pos.relative(direction))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Rebuild materials from every position the player has ever edited for this
	 * imagination (prior saves + this session). Older 1.0.2/1.0.3 saves without
	 * stored positions fall back to merging previous tallies with this session
	 * and keep positions unset so later re-edits do not drop the old tallies.
	 */
	private void attachPlayerMaterials(Imagination diff) {
		Set<BlockPos> edited = Set.copyOf(playerTouchedBlocks);
		PlayerMaterials fromTouches = PlayerMaterials.fromTouchedPositions(edited, diff);
		boolean hadStoredPositions = working != null && working.playerEditedPositions() != null;
		if (!hadStoredPositions && working != null && working.playerMaterials() != null) {
			diff.setPlayerMaterials(PlayerMaterials.merge(working.playerMaterials(), fromTouches));
			diff.setPlayerEditedPositions(null);
			return;
		}
		diff.setPlayerMaterials(fromTouches);
		diff.setPlayerEditedPositions(edited);
	}

	public void exitEdit(Minecraft client, boolean saved) {
		if (mode != ImaginationMode.EDITING) {
			return;
		}

		if (privateCopy) {
			if (privateCopyOwner != null) {
				privateCopyOwner.saved = saved;
			}
			Sandbox.INSTANCE.leave(client);
			return;
		}

		client.gui.setScreen(null);
		if (sessionSnapshot != null) {
			Set<BlockPos> clientPositions = clientRestorePositions();
			sessionSnapshot.restore(client);
			if (client.level instanceof ClientLevel clientLevel) {
				restoringWorld = true;
				try {
					sessionSnapshot.refreshClient(clientLevel, clientPositions);
				} finally {
					restoringWorld = false;
				}
			}
			restoreBody(client);
		}

		restoreInventory(client.player);
		setCreativeMode(client, false);
		ImaginationWorldControls.INSTANCE.endSession(client);
		ImaginationRecovery.clear(client);
		ImaginationRecovery.clearPendingWorldRevert(client);
		clearSessionState();

		if (client.player != null) {
			if (saved) {
				client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.load_hint"));
			} else {
				client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.edit_exit"));
			}
		}
	}

	public void prepareForWorldSave(Minecraft client) {
		if (mode != ImaginationMode.EDITING || privateCopy) {
			return;
		}

		GameType restoreMode = previousGameType != null ? previousGameType : GameType.SURVIVAL;
		ItemStack[] invCopy = copyInventorySnapshot();
		int selected = selectedSlotSnapshot;
		Vec3 body = bodyPosition;
		float yRot = bodyYRot;
		float xRot = bodyXRot;
		WorldSnapshot snapshot = sessionSnapshot;
		Set<BlockPos> dirty = Set.copyOf(sessionDirty);
		MinecraftServer server = client.getSingleplayerServer();
		UUID uuid = client.player != null ? client.player.getUUID() : null;

		if (snapshot != null) {
			quitGuardActive = true;
			quitGuardSnapshot = snapshot;
			quitGuardDirty = dirty;
			quitGuardPlayer = uuid;
			quitGuardDimension = client.level != null ? client.level.dimension() : null;
		}

		autoSaveDisconnected(client);

		ImaginationWorldControls.INSTANCE.endSession(client);

		if (uuid != null) {
			ImaginationRecovery.write(
				client,
				uuid,
				restoreMode,
				invCopy,
				selected,
				body,
				yRot,
				xRot
			);
		}

		if (server != null && snapshot != null) {
			Runnable restoreWorldAndPlayer = () -> {
				ensureWorldRevertedBeforeSave(server);
				var serverPlayer = uuid != null ? server.getPlayerList().getPlayer(uuid) : null;
				if (serverPlayer == null) {
					SurvivalCreativityMod.LOGGER.warn(
						"prepareForWorldSave: ServerPlayer missing — quit-guard + pending revert kept");
					return;
				}
				serverPlayer.setGameMode(restoreMode);
				if (invCopy.length > 0) {
					Inventory inventory = serverPlayer.getInventory();
					int size = Math.min(invCopy.length, inventory.getContainerSize());
					for (int i = 0; i < size; i++) {
						inventory.setItem(i, invCopy[i].copy());
					}
					inventory.setSelectedSlot(selected);
				}
				if (body != null) {
					serverPlayer.teleportTo(body.x, body.y, body.z);
					serverPlayer.setYRot(yRot);
					serverPlayer.setXRot(xRot);
					serverPlayer.setDeltaMovement(Vec3.ZERO);
				}
				server.getPlayerList().saveAll();
			};
			try {
				if (server.isSameThread()) {
					restoreWorldAndPlayer.run();
				} else {
					server.executeBlocking(restoreWorldAndPlayer);
				}
			} catch (Exception e) {
				SurvivalCreativityMod.LOGGER.warn(
					"prepareForWorldSave immediate restore failed — relying on save mixin / join revert", e);
			}
		}

		if (client.player != null) {
			if (body != null) {
				client.player.snapTo(body.x, body.y, body.z, yRot, xRot);
				client.player.setDeltaMovement(Vec3.ZERO);
			}
			if (invCopy.length > 0) {
				Inventory inventory = client.player.getInventory();
				int size = Math.min(invCopy.length, inventory.getContainerSize());
				for (int i = 0; i < size; i++) {
					inventory.setItem(i, invCopy[i].copy());
				}
				inventory.setSelectedSlot(selected);
			}
			var abilities = client.player.getAbilities();
			restoreMode.updatePlayerAbilities(abilities);
			abilities.flying = false;
		}
		if (client.gameMode != null) {
			client.gameMode.setLocalMode(restoreMode);
		}

		clearSessionState();
		preview = null;
		ghostEntities = List.of();
		suppressedPreview.clear();
	}

	public void ensureWorldRevertedBeforeSave(MinecraftServer server) {
		if (!quitGuardActive || quitGuardSnapshot == null || server == null) {
			return;
		}
		restoringWorld = true;
		try {
			for (var level : server.getAllLevels()) {
				if (quitGuardDimension != null && !level.dimension().equals(quitGuardDimension)) {
					continue;
				}
				if (!quitGuardDirty.isEmpty()) {
					quitGuardSnapshot.restorePositions(level, quitGuardDirty);
				}
				quitGuardSnapshot.revertDifferences(level, quitGuardPlayer);
			}
			SurvivalCreativityMod.LOGGER.info(
				"Quit-guard reverted imagination blocks before world save ({} dirty tracked)",
				quitGuardDirty.size());
		} catch (Exception e) {
			SurvivalCreativityMod.LOGGER.error("Quit-guard world revert failed", e);
		} finally {
			restoringWorld = false;
		}
	}

	private void clearQuitGuard() {
		quitGuardActive = false;
		quitGuardSnapshot = null;
		quitGuardDirty = Set.of();
		quitGuardPlayer = null;
		quitGuardDimension = null;
	}

	private void autoSaveDisconnected(Minecraft client) {
		if (sessionSnapshot == null && quitGuardSnapshot == null) {
			return;
		}
		WorldSnapshot snapshot = sessionSnapshot != null ? sessionSnapshot : quitGuardSnapshot;
		if (working == null || client.level == null || snapshot == null) {
			return;
		}
		try {
			ClientLevel seen = client.level;
			Imagination[] holder = new Imagination[1];
			MinecraftServer server = client.getSingleplayerServer();
			ServerLevel world = server == null ? null : server.getLevel(seen.dimension());
			if (world != null) {
				// The client only knows what is around the player right now.
				server.executeBlocking(() -> holder[0] =
					snapshot.createDiff(world, working.name(), UUID.randomUUID(), System.currentTimeMillis()));
			} else {
				holder[0] = snapshot.createDiff(seen, working.name(), UUID.randomUUID(), System.currentTimeMillis());
			}
			Imagination diff = holder[0];
			if (diff == null || diff.isEmpty()) {
				return;
			}
			// Everything that changed has to be undone, but only the player's work is worth keeping.
			// Undoing the placement of an entity removes it, which isn't for one that was there before.
			Map<UUID, EntityChange> undoEntities = new LinkedHashMap<>(diff.entityChanges());
			undoEntities.values().removeIf(change -> change.placement() && snapshot.hadEntity(change.uuid()));
			ImaginationRecovery.writePendingWorldRevert(client,
				new Imagination(diff.id(), diff.name(), diff.createdAt(), diff.changes(), undoEntities));
			Imagination edits = onlyEdits(diff, working);
			if (edits.isEmpty()) {
				return;
			}
			Imagination kept = new Imagination(
				UUID.randomUUID(),
				interruptedName(),
				System.currentTimeMillis(),
				edits.changes(),
				edits.entityChanges()
			).markOnlyEdits();
			ImaginationStorage.save(client, kept);
			SurvivalCreativityMod.LOGGER.info("Auto-saved interrupted imagination as \"{}\"", kept.name());
		} catch (Exception e) {
			SurvivalCreativityMod.LOGGER.error("Failed to auto-save disconnected imagination", e);
		}
	}

	private static String interruptedName() {
		return "Disconnected " + java.time.LocalDateTime.now()
			.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
	}

	/** Saves what was built in a private copy that has to close early. Returns its name. */
	private @Nullable String keepInterrupted(Minecraft client, @Nullable Imagination diff) {
		if (diff == null || diff.isEmpty()) {
			return null;
		}
		try {
			Imagination kept = new Imagination(
				UUID.randomUUID(),
				interruptedName(),
				System.currentTimeMillis(),
				diff.changes(),
				diff.entityChanges(),
				diff.playerMaterials(),
				diff.playerEditedPositions()
			).markOnlyEdits();
			ImaginationStorage.save(client, kept);
			SurvivalCreativityMod.LOGGER.info("Auto-saved interrupted imagination as \"{}\"", kept.name());
			return kept.name();
		} catch (IOException | RuntimeException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to auto-save interrupted imagination", e);
			return null;
		}
	}

	public void applyPendingRecovery(Minecraft client) {
		if (client.player == null) {
			return;
		}
		MinecraftServer server = client.getSingleplayerServer();
		if (server == null) {
			ImaginationRecovery.clear(client);
			ImaginationRecovery.clearPendingWorldRevert(client);
			clearQuitGuard();
			return;
		}

		boolean hadPlayerCheckpoint = ImaginationRecovery.exists(client);
		boolean hadWorldRevert = ImaginationRecovery.hasPendingWorldRevert(client);
		if (!hadPlayerCheckpoint && !hadWorldRevert && !quitGuardActive) {
			return;
		}

		UUID uuid = client.player.getUUID();
		boolean[] ok = {false};
		try {
			server.executeBlocking(() -> {
				var serverPlayer = server.getPlayerList().getPlayer(uuid);
				if (serverPlayer == null) {
					return;
				}
				if (hadPlayerCheckpoint) {
					ok[0] = ImaginationRecovery.applyTo(serverPlayer, client);
				}
				if (quitGuardActive && quitGuardSnapshot != null) {
					ensureWorldRevertedBeforeSave(server);
					ok[0] = true;
				}
				if (hadWorldRevert) {
					if (ImaginationRecovery.applyPendingWorldRevert(serverPlayer.level(), client)) {
						ok[0] = true;
						ImaginationRecovery.clearPendingWorldRevert(client);
					}
				} else {
					ImaginationRecovery.clearPendingWorldRevert(client);
				}
				server.saveEverything(false, true, true);
			});
		} catch (Exception e) {
			SurvivalCreativityMod.LOGGER.warn("Failed to apply recovery on server join", e);
		}
		if (hadPlayerCheckpoint) {
			ImaginationRecovery.applyTo(client.player, client);
			ImaginationRecovery.clear(client);
		}
		clearQuitGuard();
		if (ok[0] || hadPlayerCheckpoint || hadWorldRevert) {
			client.player.sendOverlayMessage(
				Component.translatable("message.survivalcreativitymod.recovery_restored"));
		}
	}

	/** A private copy is closed by {@link Sandbox} itself, so this only concerns the player's own save. */
	public void abortSessionForDisconnect(Minecraft client) {
		prepareForWorldSave(client);
	}

	/** After disconnect saves finish — drop in-memory quit-guard (pending file remains for join). */
	public void onDisconnectFinished() {
		PrefabPlacement.INSTANCE.stop();
		clearQuitGuard();
	}

	/**
	 * Positions that must be forced back on the client after imagination ends.
	 * Server restore packets often leave the local chunk mesh showing old blocks
	 * until the player interacts — especially after editing an existing hologram.
	 */
	private Set<BlockPos> clientRestorePositions() {
		Set<BlockPos> positions = new HashSet<>(sessionDirty);
		positions.addAll(playerTouchedBlocks);
		if (working != null) {
			positions.addAll(working.changes().keySet());
		}
		return positions;
	}

	private ItemStack[] copyInventorySnapshot() {
		ItemStack[] copy = new ItemStack[inventorySnapshot.length];
		for (int i = 0; i < inventorySnapshot.length; i++) {
			copy[i] = inventorySnapshot[i] == null ? ItemStack.EMPTY : inventorySnapshot[i].copy();
		}
		return copy;
	}

	private void clearSessionState() {
		EditTracker.INSTANCE.end();
		working = null;
		sessionSnapshot = null;
		privateCopy = false;
		sessionDirty.clear();
		playerTouchedBlocks.clear();
		restoringWorld = false;
		inventorySnapshot = new ItemStack[0];
		bodyPosition = null;
		mode = ImaginationMode.IDLE;
	}

	/** Record a block the local player just placed or broke while imagining. */
	public void recordPlayerBlockEdit(BlockPos pos) {
		if (!isEditing() || pos == null) {
			return;
		}
		playerTouchedBlocks.add(pos.immutable());
	}

	public void ensureSessionBlockCaptured(Level level, BlockPos pos) {
		if (!isEditing() || restoringWorld || sessionSnapshot == null || level == null) {
			return;
		}
		if (privateCopy && level.isClientSide()) {
			// The private server is the one that knows; a client level may even be the real world's.
			return;
		}
		sessionSnapshot.ensureCaptured(level, pos);
	}

	/** A new entity, as opposed to one that came with a chunk. */
	public void onSessionEntityAdded(Entity entity) {
		WorldSnapshot snapshot = sessionSnapshot;
		if (isEditing() && snapshot != null) {
			snapshot.onEntityAdded(entity);
		}
	}

	public void onSessionBlockChanged(BlockPos pos, BlockState state) {
		if (!isEditing() || privateCopy || restoringWorld || sessionSnapshot == null) {
			return;
		}
		if (!sessionSnapshot.contains(pos)) {
			return;
		}
		BlockState original = sessionSnapshot.getBlock(pos);
		BlockPos key = pos.immutable();
		if (original != null && original.equals(state)) {
			sessionDirty.remove(key);
		} else {
			sessionDirty.add(key);
		}
	}

	public void openMenu(Minecraft client) {
		if (client.level == null || client.player == null) {
			return;
		}
		if (mode == ImaginationMode.EDITING) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.exit_edit_first"));
			return;
		}
		List<Imagination> list = ImaginationStorage.loadAll(client, client.level);
		client.gui.setScreen(new ImaginationListScreen(list));
	}

	public void startPreview(Minecraft client, Imagination imagination) {
		if (client.player == null) {
			return;
		}
		if (mode == ImaginationMode.EDITING) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.exit_edit_first"));
			return;
		}
		PrefabPlacement.INSTANCE.stop();
		showPreview(client, imagination);
		client.gui.setScreen(null);
		client.player.sendOverlayMessage(
			Component.translatable("message.survivalcreativitymod.preview_start", imagination.name()));
	}

	/** Switches the shown hologram (null for none) without telling the player. */
	public void showPreview(Minecraft client, @Nullable Imagination imagination) {
		if (mode == ImaginationMode.EDITING) {
			return;
		}
		if (imagination == null) {
			clearPreview(client, false);
			return;
		}
		preview = imagination;
		suppressedPreview.clear();
		HologramSettings.applySliceFromImagination(imagination);
		seedSatisfiedPreview(client.level);
		rebuildGhostEntities(client.level);
		mode = ImaginationMode.PREVIEWING;
	}

	/** Hide hologram markers for work already done in the live world. */
	private void seedSatisfiedPreview(ClientLevel level) {
		if (preview == null || level == null) {
			return;
		}
		for (var entry : preview.changes().entrySet()) {
			BlockPos pos = entry.getKey();
			BlockChange change = entry.getValue();
			BlockState real = level.getBlockState(pos);
			if (change.placement()) {
				if (real.equals(change.imaginedState())) {
					suppressedPreview.add(pos.immutable());
				}
			} else if (real.isAir()) {
				suppressedPreview.add(pos.immutable());
			}
		}
	}

	public void clearPreview(Minecraft client, boolean notify) {
		if (mode != ImaginationMode.PREVIEWING) {
			return;
		}
		preview = null;
		suppressedPreview.clear();
		ghostEntities = List.of();
		mode = ImaginationMode.IDLE;
		if (notify && client.player != null) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.preview_hide"));
		}
	}

	private void rebuildGhostEntities(ClientLevel level) {
		if (preview == null || level == null) {
			ghostEntities = List.of();
			return;
		}
		ghostEntities = createGhostEntities(level, preview);
	}

	/** Stand-ins for an imagination's entities, for drawing only. */
	public static List<GhostEntity> createGhostEntities(ClientLevel level, Imagination imagination) {
		List<GhostEntity> built = new ArrayList<>();
		for (EntityChange change : imagination.entityChanges().values()) {
			if (!ImaginedEntities.isTrackedData(change.data(), level)) {
				continue;
			}
			Entity entity = EntityNbt.load(level, change.data());
			if (entity == null) {
				continue;
			}
			entity.setId(GHOST_ENTITY_IDS.getAndDecrement());
			EntityNbt.freezeForHologram(entity);
			built.add(new GhostEntity(entity, change.placement()));
		}
		return Collections.unmodifiableList(built);
	}

	public void onRealBlockPlaced(BlockPos pos) {
		if (!isPreviewing() || preview == null) {
			return;
		}
		BlockChange change = preview.get(pos);
		if (change != null && change.placement()) {
			suppressedPreview.add(pos.immutable());
		}
	}

	public void onRealBlockBroken(BlockPos pos, BlockState brokenState) {
		if (!isPreviewing() || preview == null) {
			return;
		}
		BlockChange change = preview.get(pos);
		if (change == null) {
			return;
		}
		if (change.placement()) {
			suppressedPreview.remove(pos);
		} else {
			suppressedPreview.add(pos.immutable());
		}
	}

	public void tick(Minecraft client) {
		// In a private copy the server's word is final, so commands like /gamemode just work.
		if (!isEditing() || privateCopy || client.gameMode == null || client.player == null) {
			return;
		}
		if (client.gameMode.getPlayerMode() != GameType.CREATIVE) {
			client.gameMode.setLocalMode(GameType.CREATIVE);
		}
	}

	private void setCreativeMode(Minecraft client, boolean creative) {
		GameType target = creative ? GameType.CREATIVE : (previousGameType != null ? previousGameType : GameType.SURVIVAL);
		if (client.gameMode != null) {
			client.gameMode.setLocalMode(target);
		}
		MinecraftServer server = client.getSingleplayerServer();
		if (server != null && client.player != null) {
			UUID uuid = client.player.getUUID();
			Runnable apply = () -> {
				var serverPlayer = server.getPlayerList().getPlayer(uuid);
				if (serverPlayer != null) {
					serverPlayer.setGameMode(target);
				}
			};
			if (server.isSameThread()) {
				apply.run();
			} else {
				server.executeBlocking(apply);
			}
		}
		if (client.player != null) {
			if (creative) {
				applyLocalCreativeAbilities(client.player, true);
			} else {
				var abilities = client.player.getAbilities();
				target.updatePlayerAbilities(abilities);
				abilities.flying = false;
				client.player.onUpdateAbilities();
			}
		}
	}

	private static void applyLocalCreativeAbilities(LocalPlayer player, boolean creative) {
		var abilities = player.getAbilities();
		if (creative) {
			abilities.mayfly = true;
			abilities.instabuild = true;
			abilities.invulnerable = true;
			abilities.mayBuild = true;
		}
	}

	private void applyImaginationToWorld(Minecraft client, Imagination imagination) {
		MinecraftServer server = client.getSingleplayerServer();
		if (server == null || client.player == null) {
			return;
		}
		UUID uuid = client.player.getUUID();
		server.executeBlocking(() -> {
			var serverPlayer = server.getPlayerList().getPlayer(uuid);
			if (serverPlayer == null) {
				return;
			}
			WorldSnapshot.applyImagination(serverPlayer.level(), imagination);
		});
	}

	private void snapshotBody(LocalPlayer player) {
		bodyPosition = player.position();
		bodyYRot = player.getYRot();
		bodyXRot = player.getXRot();
	}

	private void restoreBody(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || bodyPosition == null) {
			return;
		}
		double x = bodyPosition.x;
		double y = bodyPosition.y;
		double z = bodyPosition.z;
		float yRot = bodyYRot;
		float xRot = bodyXRot;
		player.snapTo(x, y, z, yRot, xRot);
		player.setDeltaMovement(Vec3.ZERO);

		MinecraftServer server = client.getSingleplayerServer();
		if (server != null) {
			UUID uuid = player.getUUID();
			Runnable teleport = () -> {
				var serverPlayer = server.getPlayerList().getPlayer(uuid);
				if (serverPlayer != null) {
					serverPlayer.teleportTo(x, y, z);
					serverPlayer.setYRot(yRot);
					serverPlayer.setXRot(xRot);
					serverPlayer.setDeltaMovement(Vec3.ZERO);
				}
			};
			if (server.isSameThread()) {
				teleport.run();
			} else {
				server.executeBlocking(teleport);
			}
		}
	}

	private void snapshotInventory(LocalPlayer player) {
		Inventory inventory = player.getInventory();
		inventorySnapshot = new ItemStack[inventory.getContainerSize()];
		for (int i = 0; i < inventorySnapshot.length; i++) {
			inventorySnapshot[i] = inventory.getItem(i).copy();
		}
		selectedSlotSnapshot = inventory.getSelectedSlot();
	}

	private void restoreInventory(LocalPlayer player) {
		if (player == null || inventorySnapshot.length == 0) {
			return;
		}
		ItemStack[] copy = copyInventorySnapshot();
		int selected = selectedSlotSnapshot;

		Inventory inventory = player.getInventory();
		int size = Math.min(copy.length, inventory.getContainerSize());
		for (int i = 0; i < size; i++) {
			inventory.setItem(i, copy[i].copy());
		}
		inventory.setSelectedSlot(selected);

		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null) {
			UUID uuid = player.getUUID();
			Runnable apply = () -> {
				var serverPlayer = server.getPlayerList().getPlayer(uuid);
				if (serverPlayer == null) {
					return;
				}
				Inventory serverInv = serverPlayer.getInventory();
				int serverSize = Math.min(copy.length, serverInv.getContainerSize());
				for (int i = 0; i < serverSize; i++) {
					serverInv.setItem(i, copy[i].copy());
				}
				serverInv.setSelectedSlot(selected);
			};
			if (server.isSameThread()) {
				apply.run();
			} else {
				server.executeBlocking(apply);
			}
		}

		inventorySnapshot = new ItemStack[0];
	}
}
