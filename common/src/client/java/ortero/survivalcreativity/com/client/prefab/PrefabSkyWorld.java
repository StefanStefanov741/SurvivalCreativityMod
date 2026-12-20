package ortero.survivalcreativity.com.client.prefab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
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
 *       front of the spawn, just off the platform's north edge, facing south toward the build.
 *       The player can move it ({@link #moveAnchor}); the build is saved relative to where it
 *       stands then and the way it faces.</li>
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

	/** Largest width and depth of a prefab. */
	public static final int BORDER_SIZE = 1000;
	/** Where blocks can be, relative to {@link #ANCHOR}: inside the border and the world's height. */
	public static final PrefabTransform.Bounds AREA = new PrefabTransform.Bounds(
		1 - BORDER_SIZE / 2, -64 - ANCHOR.getY(), 1 - BORDER_SIZE / 2 - ANCHOR.getZ(),
		BORDER_SIZE / 2, 319 - ANCHOR.getY(), BORDER_SIZE / 2 - ANCHOR.getZ());
	/** Chunks around the platform that are always loaded. */
	private static final int CHUNK_RADIUS = 2;
	private static final long NOON = 6000L;

	/** Values that differ between two otherwise identical entities and mean nothing to a prefab. */
	private static final String[] VOLATILE_ENTITY_DATA = {
		"UUID", "Motion", "OnGround", "Air", "Fire", "fall_distance", "PortalCooldown", "invulnerable_time"
	};

	/** Where the green figure stands, and the way it faces. */
	public record Anchor(BlockPos pos, Direction facing) {
		public static final Anchor DEFAULT = new Anchor(ANCHOR, Direction.SOUTH);
	}

	private final @Nullable Prefab prefab;
	private volatile Anchor anchor = Anchor.DEFAULT;
	private final CompoundTag playerItems;
	private volatile BlockPos spawn = SPAWN;
	/**
	 * Every chunk something was built in, and those around it. They stay loaded, so saving never
	 * misses a part of the build, however far away the player is. Server thread only.
	 */
	private final LongSet builtChunks = new LongLinkedOpenHashSet();
	private long lastBuiltChunk = ChunkPos.INVALID_CHUNK_POS;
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

	public Anchor anchor() {
		return anchor;
	}

	/** Server thread only, like {@link #capture}, so a capture never sees half a move. */
	public void moveAnchor(BlockPos pos, Direction facing) {
		anchor = new Anchor(pos.immutable(), facing);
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

		for (int x = -CHUNK_RADIUS; x <= CHUNK_RADIUS; x++) {
			for (int z = -CHUNK_RADIUS; z <= CHUNK_RADIUS; z++) {
				keepLoaded(level, x, z);
			}
		}
		if (prefab != null) {
			anchor = new Anchor(ANCHOR.offset(intoBuildArea(prefab)), Direction.SOUTH);
			// Asked for all at once, they load in parallel.
			BlockPos at = anchor.pos();
			prefab.blocks().keySet().forEach(pos -> onChanged(level, pos.offset(at)));
		}
		builtChunks.forEach(chunk -> level.getChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)));
		if (prefab != null) {
			applyPrefab(level, prefab);
		}
		placePlatform(level);
		spawn = findSafeSpawn(level);
	}

	@Override
	public void onChanged(ServerLevel level, BlockPos pos) {
		int x = SectionPos.blockToSectionCoord(pos.getX());
		int z = SectionPos.blockToSectionCoord(pos.getZ());
		long chunk = ChunkPos.pack(x, z);
		if (chunk == lastBuiltChunk || !isInBuildArea(level, pos)) {
			return;
		}
		lastBuiltChunk = chunk;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				keepLoaded(level, x + dx, z + dz);
			}
		}
	}

	private void keepLoaded(ServerLevel level, int x, int z) {
		if (builtChunks.add(ChunkPos.pack(x, z))) {
			level.getChunkSource().updateChunkForced(new ChunkPos(x, z), true);
		}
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

	/**
	 * How far the figure moves from where it usually stands so that all of {@code prefab} is in
	 * the build area. Nothing for most: only one saved with the figure moved far out needs it.
	 */
	private static Vec3i intoBuildArea(Prefab prefab) {
		PrefabTransform.Bounds bounds = PrefabTransform.bounds(prefab.contents());
		if (bounds == null) {
			return Vec3i.ZERO;
		}
		return new Vec3i(
			shift(bounds.minX(), bounds.maxX(), AREA.minX(), AREA.maxX()),
			shift(bounds.minY(), bounds.maxY(), AREA.minY(), AREA.maxY()),
			shift(bounds.minZ(), bounds.maxZ(), AREA.minZ(), AREA.maxZ()));
	}

	private static int shift(int min, int max, int areaMin, int areaMax) {
		if (min < areaMin) {
			return areaMin - min;
		}
		return max > areaMax ? Math.max(areaMax - max, areaMin - min) : 0;
	}

	/** Pastes a saved prefab exactly as it was captured (no neighbour reshaping). */
	private void applyPrefab(ServerLevel level, Prefab prefab) {
		var registries = level.registryAccess();
		BlockPos at = anchor.pos();
		for (Map.Entry<BlockPos, Prefab.PrefabBlock> entry : prefab.blocks().entrySet()) {
			BlockPos pos = at.offset(entry.getKey());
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
			Entity entity = EntityNbt.load(level, PrefabTransform.moveEntity(tag, at));
			if (entity != null) {
				level.tryAddFreshEntityWithPassengers(entity);
			}
		}
	}

	/**
	 * Everything built in the sky world, relative to the green figure and turned so that it faces
	 * south, as {@link Prefab} keeps it. Bedrock is a building aid (the platform and B-summoned
	 * blocks) and is never part of a prefab. Runs on the private server's thread.
	 */
	public Prefab.Contents capture(ServerLevel level) {
		Map<BlockPos, Prefab.PrefabBlock> blocks = new LinkedHashMap<>();
		var registries = level.registryAccess();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (long key : builtChunks.toLongArray()) {
			LevelChunk chunk = level.getChunk(ChunkPos.getX(key), ChunkPos.getZ(key));
			LevelChunkSection[] sections = chunk.getSections();
			for (int index = 0; index < sections.length; index++) {
				LevelChunkSection section = sections[index];
				if (section.hasOnlyAir()) {
					continue;
				}
				int baseX = chunk.getPos().getMinBlockX();
				int baseY = level.getSectionYFromSectionIndex(index) << 4;
				int baseZ = chunk.getPos().getMinBlockZ();
				for (int y = 0; y < 16; y++) {
					for (int z = 0; z < 16; z++) {
						for (int x = 0; x < 16; x++) {
							BlockState state = section.getBlockState(x, y, z);
							if (state.isAir() || state.is(Blocks.BEDROCK)) {
								continue;
							}
							cursor.set(baseX + x, baseY + y, baseZ + z);
							CompoundTag be = state.hasBlockEntity()
								? BlockChange.saveBlockEntity(chunk.getBlockEntity(cursor), registries)
								: null;
							blocks.put(cursor.subtract(ANCHOR), new Prefab.PrefabBlock(state, be));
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
				entities.add(PrefabTransform.moveEntity(withoutNoise(tag), ANCHOR.multiply(-1)));
			}
		}
		Anchor anchor = this.anchor;
		Prefab.Contents contents = PrefabTransform.move(new Prefab.Contents(blocks, entities), ANCHOR.subtract(anchor.pos()));
		return PrefabTransform.rotate(contents, PrefabTransform.toSouthFrom(anchor.facing()));
	}

	/** Copy of saved entity data (and its passengers') without what differs from copy to copy. */
	static CompoundTag withoutNoise(CompoundTag source) {
		CompoundTag tag = source.copy();
		for (String key : VOLATILE_ENTITY_DATA) {
			tag.remove(key);
		}
		ListTag passengers = tag.getListOrEmpty("Passengers");
		if (!passengers.isEmpty()) {
			ListTag cleaned = new ListTag();
			for (int i = 0; i < passengers.size(); i++) {
				cleaned.add(withoutNoise(passengers.getCompoundOrEmpty(i)));
			}
			tag.put("Passengers", cleaned);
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
