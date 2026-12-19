package ortero.survivalcreativity.com.client.prefab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.EntityNbt;
import ortero.survivalcreativity.com.client.imagination.ImaginedEntities;
import ortero.survivalcreativity.com.client.sandbox.SandboxGenerator;
import ortero.survivalcreativity.com.client.sandbox.SandboxPlayerData;
import ortero.survivalcreativity.com.client.sandbox.SandboxRules;
import ortero.survivalcreativity.com.client.sandbox.SandboxServer;
import ortero.survivalcreativity.com.client.sandbox.SandboxWorld;

/**
 * The prefab "sky world": an empty, private world hosted on this computer only, so nothing
 * built here can touch a real one.
 *
 * Layout (world coordinates):
 * <ul>
 *   <li>3×3 bedrock platform centred on {@link #PLATFORM_CENTER}; the player spawns on it.</li>
 *   <li>The placement anchor (green player hologram) stands at {@link #ANCHOR}, two blocks in
 *       front of the spawn, just off the platform's north edge, facing south toward the build.</li>
 *   <li>A world border fences a {@link #BORDER_SIZE}-block square build area.</li>
 * </ul>
 */
public final class PrefabSkyWorld implements SandboxWorld {
	public static final BlockPos PLATFORM_CENTER = new BlockPos(0, 64, 0);
	/** Feet block of the player spawn, standing on the platform. */
	public static final BlockPos SPAWN = PLATFORM_CENTER.above();
	/** Feet block of the green hologram: spawn position minus two blocks (north), facing south. */
	public static final BlockPos ANCHOR = SPAWN.north(2);
	/** Spawn faces north, so the green hologram (and where you'll stand) is right in view. */
	public static final float SPAWN_YAW = 180.0F;
	private static final float SPAWN_PITCH = 15.0F;

	public static final double BORDER_SIZE = 192.0;
	/** Chunks kept loaded around the origin; must cover the whole border. */
	private static final int CHUNK_RADIUS = 6;
	private static final long NOON = 6000L;

	/** Values that differ between two otherwise identical entities and mean nothing to a prefab. */
	private static final String[] VOLATILE_ENTITY_DATA = {
		"UUID", "Motion", "OnGround", "Air", "Fire", "fall_distance", "PortalCooldown", "invulnerable_time"
	};

	private final @Nullable Prefab prefab;
	private final CompoundTag playerItems;
	private volatile BlockPos spawn = SPAWN;
	private volatile Prefab.@Nullable Contents initialContents;

	public PrefabSkyWorld(@Nullable Prefab prefab, CompoundTag playerItems) {
		this.prefab = prefab;
		this.playerItems = playerItems;
	}

	/**
	 * Whether {@code contents} is different from what the world held when the player arrived.
	 * Compared with a capture rather than the saved prefab: placing it can normalise data.
	 */
	public boolean isChanged(Prefab.Contents contents) {
		Prefab.Contents initial = initialContents;
		return !contents.isEmpty() && (initial == null || !contents.sameBuild(initial));
	}

	/** Call on the private server's thread once the player has arrived. */
	public void rememberInitialContents(ServerLevel level) {
		initialContents = capture(level);
	}

	@Override
	public String name() {
		return "Prefab Builder";
	}

	@Override
	public Holder<DimensionType> dimensionType(HolderLookup.Provider registries) {
		return registries.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
	}

	@Override
	public SandboxGenerator generator(HolderLookup.Provider registries) {
		DimensionType type = dimensionType(registries).value();
		return new SandboxGenerator(SandboxGenerator.plains(registries), null, type.minY(), type.height(), type.minY());
	}

	@Override
	public boolean isFlat() {
		return true;
	}

	@Override
	public BlockPos spawnPos() {
		return SPAWN;
	}

	@Override
	public float spawnYaw() {
		return SPAWN_YAW;
	}

	@Override
	public CompoundTag playerData() {
		return SandboxPlayerData.at(playerItems, Vec3.atBottomCenterOf(spawn), SPAWN_YAW, SPAWN_PITCH);
	}

	@Override
	public void prepare(SandboxServer server, ServerLevel level) {
		SandboxRules.applyQuietWorld(server);
		// A steady, bright noon.
		server.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
		server.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
		server.clockManager().setTotalTicks(server.registryAccess().getOrThrow(WorldClocks.OVERWORLD), NOON);

		var border = level.getWorldBorder();
		border.setCenter(PLATFORM_CENTER.getX() + 0.5, PLATFORM_CENTER.getZ() + 0.5);
		border.setSize(BORDER_SIZE);
		border.setDamagePerBlock(0.0);
		border.setWarningBlocks(0);

		// The whole build area stays loaded, so saving never misses a part of the build.
		for (int x = -CHUNK_RADIUS; x <= CHUNK_RADIUS; x++) {
			for (int z = -CHUNK_RADIUS; z <= CHUNK_RADIUS; z++) {
				level.getChunkSource().updateChunkForced(new ChunkPos(x, z), true);
			}
		}
		for (int x = -CHUNK_RADIUS; x <= CHUNK_RADIUS; x++) {
			for (int z = -CHUNK_RADIUS; z <= CHUNK_RADIUS; z++) {
				level.getChunk(x, z);
			}
		}
		if (prefab != null) {
			applyPrefab(level, prefab);
		}
		placePlatform(level);
		spawn = findSafeSpawn(level);
	}

	/** Restores the 3×3 bedrock platform, without overwriting anything already built there. */
	private static void placePlatform(ServerLevel level) {
		BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos pos = PLATFORM_CENTER.offset(dx, 0, dz);
				if (level.getBlockState(pos).isAir()) {
					level.setBlock(pos, bedrock, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
	}

	/** Pastes a saved prefab exactly as it was captured (no neighbour reshaping). */
	private static void applyPrefab(ServerLevel level, Prefab prefab) {
		var registries = level.registryAccess();
		for (Map.Entry<BlockPos, Prefab.PrefabBlock> entry : prefab.blocks().entrySet()) {
			BlockPos pos = ANCHOR.offset(entry.getKey());
			if (!isInBuildArea(level, pos)) {
				continue;
			}
			Prefab.PrefabBlock block = entry.getValue();
			level.setBlock(pos, block.state(), Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
			CompoundTag beTag = block.blockEntity();
			if (beTag != null) {
				BlockEntity be = level.getBlockEntity(pos);
				if (be != null) {
					try {
						be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, beTag));
						be.setChanged();
					} catch (Exception e) {
						SurvivalCreativityMod.LOGGER.warn("Failed to load prefab block entity at {}", pos, e);
					}
				}
			}
		}
		for (CompoundTag tag : prefab.entities()) {
			Entity entity = EntityNbt.load(level, shifted(tag, ANCHOR));
			if (entity != null) {
				level.tryAddFreshEntityWithPassengers(entity);
			}
		}
	}

	/**
	 * Everything built in the sky world, relative to {@link #ANCHOR}. Bedrock is a building
	 * aid (the platform and B-summoned blocks) and is never part of a prefab. Runs on the
	 * private server's thread.
	 */
	public static Prefab.Contents capture(ServerLevel level) {
		Map<BlockPos, Prefab.PrefabBlock> blocks = new LinkedHashMap<>();
		var registries = level.registryAccess();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int cx = -CHUNK_RADIUS; cx <= CHUNK_RADIUS; cx++) {
			for (int cz = -CHUNK_RADIUS; cz <= CHUNK_RADIUS; cz++) {
				LevelChunk chunk = level.getChunk(cx, cz);
				LevelChunkSection[] sections = chunk.getSections();
				for (int index = 0; index < sections.length; index++) {
					LevelChunkSection section = sections[index];
					if (section.hasOnlyAir()) {
						continue;
					}
					int baseX = cx << 4;
					int baseY = level.getSectionYFromSectionIndex(index) << 4;
					int baseZ = cz << 4;
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								BlockState state = section.getBlockState(x, y, z);
								if (state.isAir() || state.is(Blocks.BEDROCK)) {
									continue;
								}
								cursor.set(baseX + x, baseY + y, baseZ + z);
								CompoundTag be = BlockChange.saveBlockEntity(level.getBlockEntity(cursor), registries);
								blocks.put(cursor.subtract(ANCHOR), new Prefab.PrefabBlock(state, be));
							}
						}
					}
				}
			}
		}

		List<CompoundTag> entities = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (!ImaginedEntities.isTracked(entity) || entity.isPassenger() || entity.isRemoved()) {
				continue;
			}
			CompoundTag tag = EntityNbt.save(entity);
			if (tag != null) {
				entities.add(shifted(tag, ANCHOR.multiply(-1)));
			}
		}
		return new Prefab.Contents(blocks, entities);
	}

	/** Copy of saved entity data (and its passengers') moved by {@code offset}, without per-copy noise. */
	private static CompoundTag shifted(CompoundTag source, Vec3i offset) {
		CompoundTag tag = source.copy();
		for (String key : VOLATILE_ENTITY_DATA) {
			tag.remove(key);
		}
		tag.read("Pos", Vec3.CODEC).ifPresent(pos ->
			tag.store("Pos", Vec3.CODEC, pos.add(offset.getX(), offset.getY(), offset.getZ())));
		tag.read("block_pos", BlockPos.CODEC).ifPresent(pos ->
			tag.store("block_pos", BlockPos.CODEC, pos.offset(offset)));
		ListTag passengers = tag.getListOrEmpty("Passengers");
		if (!passengers.isEmpty()) {
			ListTag moved = new ListTag();
			for (int i = 0; i < passengers.size(); i++) {
				moved.add(shifted(passengers.getCompoundOrEmpty(i), offset));
			}
			tag.put("Passengers", moved);
		}
		return tag;
	}

	public static boolean isInBuildArea(Level level, BlockPos pos) {
		return level.getWorldBorder().isWithinBounds(pos) && level.isInsideBuildHeight(pos.getY());
	}

	/** Lowest standing spot at the spawn column — the build may now cover the platform. */
	public static BlockPos findSafeSpawn(Level level) {
		BlockPos.MutableBlockPos pos = SPAWN.mutable();
		while (pos.getY() < level.getMaxY() - 2) {
			if (isClear(level, pos) && isClear(level, pos.above())) {
				return pos.immutable();
			}
			pos.move(0, 1, 0);
		}
		return SPAWN;
	}

	private static boolean isClear(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getCollisionShape(level, pos).isEmpty();
	}
}
