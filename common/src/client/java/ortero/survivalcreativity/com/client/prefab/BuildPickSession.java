package ortero.survivalcreativity.com.client.prefab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.ModKeys;
import ortero.survivalcreativity.com.client.gui.SavePrefabScreen;
import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.EntityNbt;
import ortero.survivalcreativity.com.client.imagination.ImaginedEntities;
import ortero.survivalcreativity.com.client.imagination.SurroundingsWorld;
import ortero.survivalcreativity.com.client.sandbox.Sandbox;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.util.ProblemReporter;

/**
 * Turns something that already stands in the player's world into a prefab.
 *
 * <p>The player goes into a private copy of their surroundings, as when imagining on a server,
 * where everything stands still. There they fly around as a ghost that can't change anything,
 * except for two green corner blocks: placed at opposite corners of a build, everything between
 * them becomes the prefab. The side the player faces when saving becomes its front.
 */
public final class BuildPickSession implements Sandbox.Owner {
	public static final BuildPickSession INSTANCE = new BuildPickSession();

	/** As many blocks as a prefab can sensibly hold; a whole mountain down to bedrock is more. */
	public static final int MAX_BLOCKS = 1_000_000;
	private static final String CORNER_KEY = SurvivalCreativityMod.MOD_ID + ":corner";
	private static final BlockState MARKER = Blocks.STAINED_GLASS.pick(DyeColor.LIME).defaultBlockState();
	private static final int CORNERS = 2;
	/** Ticks between checks that the player still has exactly their corner blocks. */
	private static final int ITEM_CHECK_TICKS = 5;
	/** How far the ghost reaches for a block to set a corner against, like a creative player. */
	private static final double REACH = 5.0;
	/** Out of reach of any block, a corner goes into the air this far ahead of the eyes. */
	private static final double AIR_DISTANCE = 3.0;
	/**
	 * Setting and taking away a corner block: no neighbour updates (water next to it mustn't flow),
	 * a chest it stands in for doesn't spill, and the block put back sets nothing off.
	 */
	private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
		| Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS | Block.UPDATE_SKIP_ON_PLACE;

	/** A corner block in the copy, and what it stands in for there. Server thread only. */
	private record Corner(BlockPos pos, BlockState original, @Nullable CompoundTag blockEntity) {
	}

	/** What K found between the corners. */
	private sealed interface Picked {
	}

	private record Build(Prefab.Contents contents) implements Picked {
	}

	private record TooMany() implements Picked {
	}

	private boolean active;
	private @Nullable SurroundingsWorld world;
	private final Corner[] corners = new Corner[CORNERS];
	/** Where the corners are, for the render thread. */
	private volatile @Nullable BlockPos[] cornerView = new BlockPos[CORNERS];
	private @Nullable Component farewell;
	private int itemCheck;

	private BuildPickSession() {
	}

	/** The player is marking a build in the private copy. */
	public boolean isActive() {
		return active;
	}

	/** Where each corner block is, null where there is none. */
	public @Nullable BlockPos corner(int index) {
		BlockPos[] view = cornerView;
		return view == null ? null : view[index];
	}

	/** Width (X) × height (Y) × depth (Z) of what is marked, or null without both corners. */
	public int @Nullable [] size() {
		BlockPos first = corner(0);
		BlockPos second = corner(1);
		if (first == null || second == null) {
			return null;
		}
		return new int[] {
			Math.abs(first.getX() - second.getX()) + 1,
			Math.abs(first.getY() - second.getY()) + 1,
			Math.abs(first.getZ() - second.getZ()) + 1
		};
	}

	// —— Starting and leaving ——

	public void start(Minecraft client) {
		LocalPlayer player = client.player;
		if (active || Sandbox.INSTANCE.isRunning() || player == null || !(client.level instanceof ClientLevel level)) {
			return;
		}
		if (!SessionStart.prepare(player)) {
			return;
		}
		SurroundingsWorld copy = SurroundingsWorld.copy(level, player, false);
		reset();
		world = copy;
		if (!Sandbox.INSTANCE.open(client, copy, this, Component.translatable("screen.survivalcreativitymod.pick_preparing"))) {
			reset();
			client.gui.setScreen(null);
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_start_failed"));
		}
	}

	@Override
	public void onEntered(Minecraft client, SandboxServer server) {
		active = true;
		server.execute(() -> {
			// Nothing moves or grows while the player looks for what to keep.
			server.tickRateManager().setFrozen(true);
			server.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 0, server);
			ServerPlayer ghost = server.owner();
			if (ghost == null) {
				return;
			}
			// Can't change anything, can't be hurt, and mobs don't notice it.
			ghost.setGameMode(GameType.ADVENTURE);
			ghost.getAbilities().mayfly = true;
			ghost.getAbilities().flying = true;
			ghost.getAbilities().invulnerable = true;
			ghost.onUpdateAbilities();
			AttributeInstance reach = ghost.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
			if (reach != null) {
				reach.setBaseValue(REACH);
			}
			Inventory inventory = ghost.getInventory();
			inventory.clearContent();
			for (int i = 0; i < CORNERS; i++) {
				inventory.setItem(i, cornerItem(i));
			}
			inventory.setSelectedSlot(0);
		});
		if (client.player != null) {
			client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.pick_welcome"));
		}
		SurvivalCreativityMod.LOGGER.info("Entered a copy of the world to pick a build");
	}

	@Override
	public void onEnded(Minecraft client, Sandbox.EndReason reason, boolean entered) {
		Component message = farewell;
		reset();
		LocalPlayer player = client.player;
		SurvivalCreativityMod.LOGGER.info("Left the copy of the world ({})", reason);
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
			case WORLD_CHANGE -> player.sendSystemMessage(Component.translatable("message.survivalcreativitymod.pick_world_changed"));
			case DEATH -> player.sendSystemMessage(Component.translatable("message.survivalcreativitymod.pick_died"));
			case FAILED -> player.sendOverlayMessage(Component.translatable(entered
				? "message.survivalcreativitymod.pick_crashed"
				: "message.survivalcreativitymod.prefab_start_failed"));
		}
	}

	private void reset() {
		active = false;
		world = null;
		farewell = null;
		itemCheck = 0;
		for (int i = 0; i < CORNERS; i++) {
			corners[i] = null;
		}
		cornerView = new BlockPos[CORNERS];
	}

	private void leave(Minecraft client, Component message) {
		farewell = message;
		Sandbox.INSTANCE.leave(client);
	}

	/** U: back to the real world, nothing kept. */
	public void discard(Minecraft client) {
		if (active) {
			leave(client, Component.translatable("message.survivalcreativitymod.pick_left"));
		}
	}

	public void showBusyHint(Minecraft client) {
		if (client.player != null) {
			client.player.sendOverlayMessage(Component.translatable(
				"message.survivalcreativitymod.pick_busy",
				ModKeys.keyName(ModKeys.save, "K"),
				ModKeys.keyName(ModKeys.hidePreview, "U")));
		}
	}

	// —— The corner blocks ——

	private static ItemStack cornerItem(int index) {
		ItemStack stack = new ItemStack(Items.STAINED_GLASS.pick(DyeColor.LIME));
		stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.survivalcreativitymod.corner", index + 1));
		stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		CompoundTag tag = new CompoundTag();
		tag.putInt(CORNER_KEY, index + 1);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/** Which corner block {@code stack} is (0 or 1), or -1. */
	private static int cornerOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? -1 : data.copyTag().getIntOr(CORNER_KEY, 0) - 1;
	}

	/**
	 * Where a right click would put the corner block in hand: in place of the block looked at, so a
	 * corner can be set into the ground and the floor of a build comes along; with no block in
	 * reach, in the air just ahead, so the top corners of a build can be set too. Null when no
	 * corner block is in hand.
	 */
	public @Nullable BlockPos cornerTarget(Minecraft client) {
		LocalPlayer player = client.player;
		if (!isInCopy() || cornerOf(player.getMainHandItem()) < 0) {
			return null;
		}
		BlockPos looked = lookedAt(player);
		if (looked != null) {
			return looked;
		}
		return BlockPos.containing(player.getEyePosition().add(player.getViewVector(1.0F).scale(AIR_DISTANCE)));
	}

	/**
	 * The block in reach under the crosshair. Mobs, item frames and the like are looked past: none
	 * of them can be used in the copy, and one standing on a build mustn't hide its blocks.
	 */
	private static @Nullable BlockPos lookedAt(LocalPlayer player) {
		return player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit
			&& hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos().immutable() : null;
	}

	/** Whether a corner block can go at {@code target}, as {@link #cornerTarget} gives it. */
	public boolean hasRoomFor(Minecraft client, BlockPos target) {
		return !isCorner(target) && client.level.isInsideBuildHeight(target.getY()) && !client.player.getBoundingBox().intersects(new AABB(target));
	}

	/**
	 * Right click: a corner block in hand goes where {@link #cornerTarget} shows. Nothing else in
	 * the copy can be used, so the click is always used up.
	 */
	public boolean onUse(Minecraft client) {
		if (!isInCopy()) {
			return false;
		}
		LocalPlayer player = client.player;
		SandboxServer server = Sandbox.INSTANCE.server();
		int index = cornerOf(player.getMainHandItem());
		BlockPos target = cornerTarget(client);
		if (index < 0 || server == null || target == null) {
			return true;
		}
		if (!hasRoomFor(client, target)) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.pick_no_room"));
			return true;
		}
		server.execute(() -> placeCorner(server, index, target));
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		return true;
	}

	/** Left click: a corner block goes back into the hotbar. Nothing else can be broken or hit. */
	public boolean onAttack(Minecraft client) {
		if (!isInCopy()) {
			return false;
		}
		SandboxServer server = Sandbox.INSTANCE.server();
		BlockPos pos = lookedAt(client.player);
		if (server != null && pos != null) {
			for (int i = 0; i < CORNERS; i++) {
				if (pos.equals(corner(i))) {
					int index = i;
					server.execute(() -> removeCorner(server, index, true));
					client.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
				}
			}
		}
		return true;
	}

	/** Holding the attack button, picking blocks and the like: nothing happens in the copy. */
	public boolean isInCopy() {
		Minecraft client = Minecraft.getInstance();
		return active && Sandbox.INSTANCE.isInside() && client.player != null && client.level != null;
	}

	private boolean isCorner(BlockPos pos) {
		return pos.equals(corner(0)) || pos.equals(corner(1));
	}

	private void placeCorner(SandboxServer server, int index, BlockPos pos) {
		ServerLevel level = server.overworld();
		ServerPlayer ghost = server.owner();
		if (!active || ghost == null || isCornerOnServer(pos)) {
			return;
		}
		if (corners[index] != null) {
			removeCorner(server, index, false);
		}
		BlockState original = level.getBlockState(pos);
		corners[index] = new Corner(pos, original, BlockChange.saveBlockEntity(level.getBlockEntity(pos), level.registryAccess()));
		level.setBlock(pos, MARKER, QUIET);
		BlockSoundSet sounds = MARKER.getSounds(level);
		sounds.placeSound().ifPresent(sound -> level.playSound(
			null, pos, sound, SoundSource.BLOCKS, (sounds.volume() + 1.0F) / 2.0F, sounds.pitch() * 0.8F));
		Inventory inventory = ghost.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (cornerOf(inventory.getItem(slot)) == index) {
				inventory.setItem(slot, ItemStack.EMPTY);
			}
		}
		publishCorners();
	}

	private void removeCorner(SandboxServer server, int index, boolean giveBack) {
		Corner corner = corners[index];
		ServerLevel level = server.overworld();
		if (corner == null) {
			return;
		}
		corners[index] = null;
		level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK, corner.pos(), Block.getId(MARKER));
		level.setBlock(corner.pos(), corner.original(), QUIET);
		if (corner.blockEntity() != null && level.getBlockEntity(corner.pos()) != null) {
			level.getBlockEntity(corner.pos()).loadWithComponents(
				TagValueInput.create(
					ProblemReporter.DISCARDING, level.registryAccess(), corner.blockEntity()));
		}
		ServerPlayer ghost = server.owner();
		if (giveBack && ghost != null) {
			giveBack(ghost.getInventory(), index);
		}
		publishCorners();
	}

	private static void giveBack(Inventory inventory, int index) {
		if (inventory.getSelectedItem().isEmpty()) {
			inventory.setItem(inventory.getSelectedSlot(), cornerItem(index));
		} else {
			inventory.add(cornerItem(index));
		}
	}

	private boolean isCornerOnServer(BlockPos pos) {
		for (Corner corner : corners) {
			if (corner != null && corner.pos().equals(pos)) {
				return true;
			}
		}
		return false;
	}

	private void publishCorners() {
		BlockPos[] view = new BlockPos[CORNERS];
		for (int i = 0; i < CORNERS; i++) {
			view[i] = corners[i] == null ? null : corners[i].pos();
		}
		cornerView = view;
	}

	/** The ghost holds its corner blocks and nothing else, whatever it tried with them. */
	public void tick(Minecraft client) {
		SandboxServer server = Sandbox.INSTANCE.server();
		if (!isInCopy() || server == null || ++itemCheck < ITEM_CHECK_TICKS) {
			return;
		}
		itemCheck = 0;
		server.execute(() -> {
			ServerPlayer ghost = server.owner();
			if (!active || ghost == null) {
				return;
			}
			for (Entity entity : server.overworld().getAllEntities()) {
				if (entity instanceof ItemEntity item && cornerOf(item.getItem()) >= 0) {
					item.discard();
				}
			}
			Inventory inventory = ghost.getInventory();
			boolean[] held = new boolean[CORNERS];
			for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
				ItemStack stack = inventory.getItem(slot);
				int index = cornerOf(stack);
				if (index >= 0 && !held[index] && corners[index] == null) {
					held[index] = true;
					stack.setCount(1);
				} else if (!stack.isEmpty()) {
					inventory.setItem(slot, ItemStack.EMPTY);
				}
			}
			ghost.containerMenu.setCarried(ItemStack.EMPTY);
			for (int i = 0; i < CORNERS; i++) {
				if (!held[i] && corners[i] == null) {
					giveBack(inventory, i);
				}
			}
		});
	}

	// —— Saving ——

	/** K: everything between the corners, as a prefab with the side the player faces in front. */
	public void requestSave(Minecraft client) {
		LocalPlayer player = client.player;
		SandboxServer server = Sandbox.INSTANCE.server();
		SurroundingsWorld copy = world;
		if (!isInCopy() || server == null || copy == null) {
			return;
		}
		BlockPos first = corner(0);
		BlockPos second = corner(1);
		if (first == null || second == null) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.pick_corners_first"));
			return;
		}
		BlockPos min = BlockPos.min(first, second);
		BlockPos max = BlockPos.max(first, second);
		if (max.getX() - min.getX() >= PrefabSkyWorld.BORDER_SIZE || max.getZ() - min.getZ() >= PrefabSkyWorld.BORDER_SIZE) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.pick_too_big"));
			return;
		}
		Direction facing = player.getDirection();
		Picked picked = server.call(() -> capture(server.overworld(), copy, min, max));
		if (picked instanceof TooMany) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.pick_too_many",
				String.format("%,d", MAX_BLOCKS)));
			return;
		}
		if (!(picked instanceof Build build) || build.contents().isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.pick_empty"));
			return;
		}
		Prefab.Contents contents = HologramPrefabs.inFrontOfFigure(build.contents(), facing);
		if (!HologramPrefabs.fits(contents)) {
			player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.pick_too_big"));
			return;
		}
		Set<String> taken = PrefabStorage.takenNameKeys(client);
		client.gui.setScreen(new SavePrefabScreen("", taken, name -> save(client, name, contents), () -> client.gui.setScreen(null)));
	}

	private void save(Minecraft client, String name, Prefab.Contents contents) {
		if (!active) {
			return;
		}
		Prefab prefab = Prefab.create(name, contents);
		try {
			PrefabStorage.save(client, prefab);
		} catch (java.io.IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to save prefab \"{}\"", name, e);
			client.gui.setScreen(null);
			if (client.player != null) {
				client.player.sendOverlayMessage(Component.translatable("message.survivalcreativitymod.prefab_save_failed"));
			}
			return;
		}
		client.gui.setScreen(null);
		leave(client, Component.translatable("message.survivalcreativitymod.prefab_saved", prefab.name()));
	}

	/**
	 * Blocks and build entities between the corners, relative to the lowest corner. The corner
	 * blocks count as what they stand in for. Only what was copied: past it there is nothing.
	 */
	private @Nullable Picked capture(ServerLevel level, SurroundingsWorld copy, BlockPos min, BlockPos max) {
		Map<BlockPos, Corner> cornerAt = new LinkedHashMap<>();
		for (Corner corner : corners) {
			if (corner != null) {
				cornerAt.put(corner.pos(), corner);
			}
		}
		var registries = level.registryAccess();
		Map<BlockPos, Prefab.PrefabBlock> blocks = new LinkedHashMap<>();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int chunkX = min.getX() >> 4; chunkX <= max.getX() >> 4; chunkX++) {
			for (int chunkZ = min.getZ() >> 4; chunkZ <= max.getZ() >> 4; chunkZ++) {
				if (!copy.isCopied(new ChunkPos(chunkX, chunkZ)) && level.getChunkSource().getChunkNow(chunkX, chunkZ) == null) {
					continue;
				}
				LevelChunk chunk = level.getChunk(chunkX, chunkZ);
				LevelChunkSection[] sections = chunk.getSections();
				for (int index = 0; index < sections.length; index++) {
					int baseY = level.getSectionYFromSectionIndex(index) << 4;
					if (sections[index].hasOnlyAir() || baseY + 15 < min.getY() || baseY > max.getY()) {
						continue;
					}
					int fromX = Math.max(min.getX(), chunkX << 4);
					int toX = Math.min(max.getX(), (chunkX << 4) + 15);
					int fromZ = Math.max(min.getZ(), chunkZ << 4);
					int toZ = Math.min(max.getZ(), (chunkZ << 4) + 15);
					int fromY = Math.max(min.getY(), baseY);
					int toY = Math.min(max.getY(), baseY + 15);
					for (int y = fromY; y <= toY; y++) {
						for (int z = fromZ; z <= toZ; z++) {
							for (int x = fromX; x <= toX; x++) {
								cursor.set(x, y, z);
								Corner corner = cornerAt.get(cursor);
								BlockState state = corner != null ? corner.original() : sections[index].getBlockState(x & 15, y & 15, z & 15);
								if (state.isAir()) {
									continue;
								}
								if (blocks.size() >= MAX_BLOCKS) {
									return new TooMany();
								}
								CompoundTag be = corner != null ? corner.blockEntity()
									: state.hasBlockEntity() ? BlockChange.saveBlockEntity(chunk.getBlockEntity(cursor), registries) : null;
								blocks.put(cursor.subtract(min), new Prefab.PrefabBlock(state, be));
							}
						}
					}
				}
			}
		}
		List<CompoundTag> entities = new ArrayList<>();
		AABB box = new AABB(min.getX(), min.getY(), min.getZ(), max.getX() + 1, max.getY() + 1, max.getZ() + 1);
		for (Entity entity : level.getEntities((Entity) null, box, entity -> ImaginedEntities.isTracked(entity) && !entity.isPassenger())) {
			CompoundTag tag = EntityNbt.save(entity);
			if (tag != null) {
				entities.add(PrefabTransform.moveEntity(PrefabSkyWorld.withoutNoise(tag), min.multiply(-1)));
			}
		}
		return new Build(new Prefab.Contents(blocks, entities));
	}
}
