package ortero.survivalcreativity.com.client.prefab;

import java.io.IOException;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.ModKeys;
import ortero.survivalcreativity.com.client.gui.PrefabConfirmScreen;
import ortero.survivalcreativity.com.client.gui.SavePrefabScreen;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;
import ortero.survivalcreativity.com.client.sandbox.SandboxPlayerData;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;

/**
 * A prefab building session in the sky world.
 *
 * <p>The sky world ({@link PrefabSkyWorld}) is a private world opened through
 * {@link Sandbox}: everything in it works like a normal creative world, while the player
 * stays connected to the real one and their body waits there.
 */
public final class PrefabSession implements Sandbox.Owner {
	public static final PrefabSession INSTANCE = new PrefabSession();

	/** How the session started — decides what K does. */
	public enum Kind {
		/** Start from scratch: K asks for a new name. */
		NEW,
		/** Edit an existing prefab: K asks to confirm, then overwrites it. */
		EDIT,
		/** Start from an existing prefab: K asks for a new, unused name. */
		COPY,
		/** Start from a hologram of the player's world: K asks for a new, unused name. */
		HOLOGRAM
	}

	/** Fall this far below the world bottom and you're put back on the platform. */
	private static final int VOID_RESCUE_DEPTH = 24;
	private static final int VOID_RESCUE_COOLDOWN_TICKS = 20;

	private boolean active;
	private Kind kind = Kind.NEW;
	private @Nullable Prefab source;
	private @Nullable PrefabSkyWorld world;
	/** Shown to the player once they are back in the real world. */
	private @Nullable Component farewell;
	/** Name an interrupted build was kept under, if any. */
	private @Nullable String keptAs;
	/** The build as it was when the private server ran into a fatal error. */
	private volatile Prefab.@Nullable Contents rescued;
	private int rescueCooldown;

	private PrefabSession() {
	}

	// —— State ——

	/** The player is in the sky world. */
	public boolean isActive() {
		return active;
	}

	public Kind kind() {
		return kind;
	}

	public @Nullable Prefab source() {
		return source;
	}

	// —— Starting ——

	public void startNew(Minecraft client) {
		start(client, Kind.NEW, null);
	}

	public void startEdit(Minecraft client, Prefab prefab) {
		start(client, Kind.EDIT, prefab);
	}

	public void startCopy(Minecraft client, Prefab prefab) {
		start(client, Kind.COPY, prefab);
	}

	/** {@code hologram} comes from {@link HologramPrefabs}. */
	public void startFromHologram(Minecraft client, Prefab hologram) {
		if (!HologramPrefabs.fits(hologram)) {
			client.gui.setScreen(null);
			if (client.player != null) {
				client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_too_big"));
			}
			return;
		}
		start(client, Kind.HOLOGRAM, hologram);
	}

	private void start(Minecraft client, Kind kind, @Nullable Prefab source) {
		LocalPlayer player = client.player;
		if (active || Sandbox.INSTANCE.isRunning() || player == null) {
			return;
		}
		if (ImaginationManager.INSTANCE.isEditing()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_exit_imagination_first"));
			return;
		}
		if (player.isDeadOrDying() || player.isSleeping()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_cannot_start"));
			return;
		}
		if (PrefabPlacement.INSTANCE.isMoving()) {
			PrefabPlacement.INSTANCE.stop();
		}
		PrefabSkyWorld world = new PrefabSkyWorld(source, SandboxPlayerData.of(player, false));
		this.kind = kind;
		this.source = source;
		this.world = world;
		this.farewell = null;
		this.keptAs = null;
		this.rescued = null;
		if (!Sandbox.INSTANCE.open(client, world, this, Component.translatable("screen.survivalcreativitymod.prefab_preparing"))) {
			resetState();
			client.gui.setScreen(null);
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_start_failed"));
		}
	}

	@Override
	public void onEntered(Minecraft client, SandboxServer server) {
		active = true;
		PrefabSkyWorld world = this.world;
		if (world != null) {
			server.execute(() -> world.rememberInitialContents(server.overworld()));
		}
		server.setRescue(() -> rescued = world == null ? null : world.capture(server.overworld()));
		if (client.player != null) {
			client.player.sendOverlayMessage(Component.translatable(switch (kind) {
				case NEW -> Sandbox.INSTANCE.bodyAtRisk() != null
					? "message.survivalcreativitymod.prefab_enter_new_remote"
					: "message.survivalcreativitymod.prefab_enter_new";
				case EDIT -> "message.survivalcreativitymod.prefab_enter_edit";
				case COPY -> "message.survivalcreativitymod.prefab_enter_copy";
				case HOLOGRAM -> "message.survivalcreativitymod.prefab_enter_hologram";
			}, source != null ? source.name() : ""));
		}
		SurvivalCreativityMod.LOGGER.info("Entered prefab sky world ({}{})", kind,
			source != null ? ", \"" + source.name() + "\"" : "");
	}

	@Override
	public void onLeaving(Minecraft client, SandboxServer server, Sandbox.EndReason reason) {
		if (reason != Sandbox.EndReason.LEFT) {
			keptAs = saveRecoveryCopy(client, server);
		}
	}

	@Override
	public void onEnded(Minecraft client, Sandbox.EndReason reason, boolean entered) {
		Component message = farewell;
		String kept = keptAs;
		resetState();
		LocalPlayer player = client.player;
		SurvivalCreativityMod.LOGGER.info("Left prefab sky world ({})", reason);
		if (player == null) {
			return;
		}
		switch (reason) {
			case LEFT -> {
				if (message != null) {
					player.sendOverlayMessage(message);
				}
			}
			case DISCONNECT -> {
			}
			case WORLD_CHANGE -> notifyInterrupted(player, "message.survivalcreativitymod.prefab_world_changed", kept);
			case DEATH -> notifyInterrupted(player, "message.survivalcreativitymod.prefab_died", kept);
			case FAILED -> {
				if (entered) {
					notifyInterrupted(player, "message.survivalcreativitymod.prefab_crashed", kept);
				} else {
					player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_start_failed"));
				}
			}
		}
	}

	private static void notifyInterrupted(LocalPlayer player, String key, @Nullable String kept) {
		player.sendSystemMessage(Component.translatable(key));
		if (kept != null) {
			player.sendSystemMessage(Component.translatable("message.survivalcreativitymod.prefab_kept", kept));
		}
	}

	private void leave(Minecraft client, Component message) {
		farewell = message;
		Sandbox.INSTANCE.leave(client);
	}

	private void resetState() {
		active = false;
		source = null;
		kind = Kind.NEW;
		world = null;
		farewell = null;
		keptAs = null;
		rescued = null;
		rescueCooldown = 0;
	}

	/** Reads the build from the private server. Null if there is no world to read. */
	private Prefab.@Nullable Contents capture() {
		SandboxServer server = Sandbox.INSTANCE.server();
		PrefabSkyWorld world = this.world;
		return server == null || world == null ? null : server.call(() -> world.capture(server.overworld()));
	}

	// —— Player actions ——

	public void showBusyHint(Minecraft client) {
		if (client.player != null) {
			client.player.sendOverlayMessage(Component.translatable(
				"message.survivalcreativitymod.prefab_busy",
				ModKeys.keyName(ModKeys.save, "K"),
				ModKeys.keyName(ModKeys.hidePreview, "U")));
		}
	}

	/** Where the green figure stands now. */
	public PrefabSkyWorld.Anchor anchor() {
		PrefabSkyWorld world = this.world;
		return world == null ? PrefabSkyWorld.Anchor.DEFAULT : world.anchor();
	}

	/**
	 * Sneak + right click on a block with an empty hand moves the green figure on top of it,
	 * facing the way the player does. True if the click was used up by that.
	 */
	public boolean onSneakUse(Minecraft client) {
		LocalPlayer player = client.player;
		ClientLevel sky = client.level;
		SandboxServer server = Sandbox.INSTANCE.server();
		PrefabSkyWorld world = this.world;
		if (!active || !Sandbox.INSTANCE.isInside() || player == null || sky == null || server == null || world == null
			|| !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()
			|| !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		BlockPos pos = hit.getBlockPos().above();
		if (!PrefabSkyWorld.isInBuildArea(sky, pos)) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_bedrock_outside"));
			return true;
		}
		Direction facing = player.getDirection();
		server.execute(() -> world.moveAnchor(pos, facing));
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		client.getSoundManager().play(SimpleSoundInstance.forUI(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.AMETHYST_BLOCK_CHIME), 1.4F, 1.0F));
		player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_anchor_moved"));
		return true;
	}

	public void summonBedrock(Minecraft client) {
		LocalPlayer player = client.player;
		ClientLevel sky = client.level;
		SandboxServer server = Sandbox.INSTANCE.server();
		if (!active || player == null || sky == null || server == null) {
			return;
		}
		BlockPos target = BlockPos.containing(player.getEyePosition()).relative(player.getDirection());
		if (!PrefabSkyWorld.isInBuildArea(sky, target)) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_bedrock_outside"));
			return;
		}
		if (!sky.getBlockState(target).canBeReplaced()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_bedrock_blocked"));
			return;
		}
		if (player.getBoundingBox().intersects(new AABB(target))) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_bedrock_too_close"));
			return;
		}
		server.execute(() -> {
			ServerLevel level = server.overworld();
			if (!level.getBlockState(target).canBeReplaced()) {
				return;
			}
			BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
			level.setBlock(target, bedrock, Block.UPDATE_ALL);
			BlockSoundSet sounds = bedrock.getSounds(level);
			sounds.placeSound().ifPresent(sound -> level.playSound(
				null, target, sound, SoundSource.BLOCKS, (sounds.volume() + 1.0F) / 2.0F, sounds.pitch() * 0.8F));
		});
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
	}

	public void requestSave(Minecraft client) {
		if (!active || client.player == null) {
			return;
		}
		Prefab.Contents contents = capture();
		if (contents == null || contents.isEmpty()) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_empty"));
			return;
		}
		if (kind == Kind.EDIT && source != null) {
			Prefab editing = source;
			client.gui.setScreen(new PrefabConfirmScreen(
				Component.translatable("screen.survivalcreativitymod.prefab_overwrite_title", editing.name()),
				Component.translatable("screen.survivalcreativitymod.prefab_overwrite_hint"),
				Component.translatable("screen.survivalcreativitymod.prefab_overwrite_confirm"),
				Component.translatable("screen.survivalcreativitymod.prefab_keep_building"),
				false,
				() -> saveOverwrite(client),
				() -> client.gui.setScreen(null)
			));
			return;
		}
		Set<String> taken = PrefabStorage.takenNameKeys(client);
		String suggestion = source == null ? "" : PrefabStorage.uniqueName(kind == Kind.COPY
			? Component.translatable("screen.survivalcreativitymod.prefab_copy_name", source.name()).getString()
			: source.name(), taken);
		client.gui.setScreen(new SavePrefabScreen(
			suggestion,
			taken,
			name -> saveAsNew(client, name),
			() -> client.gui.setScreen(null)
		));
	}

	public void requestDiscard(Minecraft client) {
		if (!active || client.player == null) {
			return;
		}
		Component hint = kind == Kind.EDIT && source != null
			? Component.translatable("screen.survivalcreativitymod.prefab_discard_hint_edit", source.name())
			: Component.translatable("screen.survivalcreativitymod.prefab_discard_hint");
		client.gui.setScreen(new PrefabConfirmScreen(
			Component.translatable("screen.survivalcreativitymod.prefab_discard_title"),
			hint,
			Component.translatable("screen.survivalcreativitymod.prefab_discard_confirm"),
			Component.translatable("screen.survivalcreativitymod.prefab_keep_building"),
			true,
			() -> leave(client, Component.translatable("message.survivalcreativitymod.prefab_discarded")),
			() -> client.gui.setScreen(null)
		));
	}

	private void saveAsNew(Minecraft client, String rawName) {
		if (!active) {
			return;
		}
		String name = rawName.trim();
		if (name.isEmpty() || PrefabStorage.takenNameKeys(client).contains(PrefabStorage.nameKey(name))) {
			// The save screen validates first; this only guards against a race with another save.
			requestSave(client);
			return;
		}
		Prefab.Contents contents = capture();
		if (contents == null || contents.isEmpty()) {
			client.gui.setScreen(null);
			return;
		}
		Prefab prefab = Prefab.create(name, contents);
		if (!write(client, prefab)) {
			return;
		}
		leave(client, Component.translatable("message.survivalcreativitymod.prefab_saved", prefab.name()));
	}

	private void saveOverwrite(Minecraft client) {
		Prefab editing = source;
		if (!active || editing == null) {
			return;
		}
		Prefab.Contents contents = capture();
		if (contents == null || contents.isEmpty()) {
			client.gui.setScreen(null);
			return;
		}
		Prefab updated = editing.withContents(contents);
		if (!write(client, updated)) {
			return;
		}
		leave(client, Component.translatable("message.survivalcreativitymod.prefab_updated", updated.name()));
	}

	private static boolean write(Minecraft client, Prefab prefab) {
		try {
			PrefabStorage.save(client, prefab);
			return true;
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to save prefab \"{}\"", prefab.name(), e);
			client.gui.setScreen(null);
			if (client.player != null) {
				client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_save_failed"));
			}
			return false;
		}
	}

	// —— Ticking ——

	public void tick(Minecraft client) {
		SandboxServer server = Sandbox.INSTANCE.server();
		if (!active || server == null || client.player == null || client.level == null) {
			return;
		}
		if (rescueCooldown > 0) {
			rescueCooldown--;
			return;
		}
		if (client.player.getY() < client.level.getMinY() - VOID_RESCUE_DEPTH) {
			rescueCooldown = VOID_RESCUE_COOLDOWN_TICKS;
			server.execute(() -> returnToPlatform(server));
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_void_rescue"));
		}
	}

	private static void returnToPlatform(SandboxServer server) {
		ServerPlayer player = server.owner();
		if (player == null) {
			return;
		}
		BlockPos spawn = PrefabSkyWorld.findSafeSpawn(server.overworld());
		player.stopFallFlying();
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		player.teleportTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
	}

	/** Keeps interrupted work as a new prefab, so a disconnect never throws a build away. */
	private @Nullable String saveRecoveryCopy(Minecraft client, SandboxServer server) {
		PrefabSkyWorld world = this.world;
		if (world == null) {
			return null;
		}
		try {
			Prefab.Contents contents = rescued;
			if (contents == null) {
				contents = capture();
			}
			if (contents == null || !world.isChanged(contents)) {
				return null;
			}
			String stamp = java.time.LocalDateTime.now()
				.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
			String base = (source != null ? source.name() : "Untitled Prefab") + " (unsaved " + stamp + ")";
			String name = PrefabStorage.uniqueName(base, PrefabStorage.takenNameKeys(client));
			PrefabStorage.save(client, Prefab.create(name, contents));
			SurvivalCreativityMod.LOGGER.info("Kept interrupted prefab build as \"{}\"", name);
			return name;
		} catch (Exception e) {
			SurvivalCreativityMod.LOGGER.error("Failed to keep interrupted prefab build", e);
			return null;
		}
	}
}
