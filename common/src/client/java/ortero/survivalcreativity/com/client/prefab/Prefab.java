package ortero.survivalcreativity.com.client.prefab;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;

import ortero.survivalcreativity.com.client.imagination.ImaginedEntities;

/**
 * A reusable blueprint built in the prefab sky world.
 *
 * Block positions are stored relative to the placement anchor — the spot marked by the
 * green player hologram in the sky world, facing {@link #ANCHOR_FACING}. When a prefab is
 * placed later, the player's own position takes the anchor's place.
 *
 * <p>The saved form is complete in itself: it names no world, server or player, so a file can
 * be handed to someone else as it is. {@link PrefabStorage} sorts out names and ids that are
 * already in use there.
 */
public final class Prefab {
	/** 1: blocks only. 2: adds "entities" (item frames, paintings, armor stands, …). */
	public static final int FORMAT_VERSION = 2;
	/** Direction the anchor (green hologram) faces: toward the build. */
	public static final String ANCHOR_FACING = "south";

	static final String UNTITLED = "Untitled Prefab";
	/**
	 * Blocks further from the anchor than this can't come from the sky world, however it was
	 * left. Keeps a broken file from stretching over the whole world.
	 */
	private static final int MAX_DISTANCE = 4096;

	private final UUID id;
	private final String name;
	private final long createdAt;
	private long modifiedAt;
	private final Contents contents;
	/** Where it is saved. Null for one that isn't (yet). */
	private final @Nullable Path file;

	/**
	 * What was built: blocks, and decorative entities as saved data. All positions are
	 * relative to the anchor.
	 */
	public record Contents(Map<BlockPos, PrefabBlock> blocks, List<CompoundTag> entities) {
		public static final Contents EMPTY = new Contents(Map.of(), List.of());

		public Contents {
			blocks = Collections.unmodifiableMap(new LinkedHashMap<>(blocks));
			entities = List.copyOf(entities);
		}

		public boolean isEmpty() {
			return blocks.isEmpty() && entities.isEmpty();
		}

		/** Same build, ignoring values entities change by themselves (air supply, motion, …). */
		public boolean sameBuild(Contents other) {
			return blocks.equals(other.blocks) && normalized().equals(other.normalized());
		}

		private Set<CompoundTag> normalized() {
			Set<CompoundTag> result = new HashSet<>();
			entities.forEach(tag -> result.add(ImaginedEntities.normalizeForCompare(tag)));
			return result;
		}
	}

	/** One block of a prefab: its state plus optional block-entity data (signs, chests, …). */
	public record PrefabBlock(BlockState state, @Nullable CompoundTag blockEntity) {
		public PrefabBlock {
			blockEntity = blockEntity == null ? null : blockEntity.copy();
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof PrefabBlock block
				&& state.equals(block.state)
				&& Objects.equals(blockEntity, block.blockEntity);
		}

		@Override
		public int hashCode() {
			return Objects.hash(state, blockEntity);
		}
	}

	public Prefab(UUID id, String name, long createdAt, long modifiedAt, Contents contents) {
		this(id, name, createdAt, modifiedAt, contents, null);
	}

	private Prefab(UUID id, String name, long createdAt, long modifiedAt, Contents contents, @Nullable Path file) {
		this.id = id;
		this.name = name;
		this.createdAt = createdAt;
		this.modifiedAt = modifiedAt;
		this.contents = contents;
		this.file = file;
	}

	public static Prefab create(String name, Contents contents) {
		long now = System.currentTimeMillis();
		return new Prefab(UUID.randomUUID(), name, now, now, contents);
	}

	/** Same identity (id, name, creation time, file), new contents — used when overwriting an edit. */
	public Prefab withContents(Contents newContents) {
		return new Prefab(id, name, createdAt, System.currentTimeMillis(), newContents, file);
	}

	/** The same prefab as it goes by among the player's own. */
	Prefab storedAs(UUID newId, String newName, Path newFile) {
		return new Prefab(newId, newName, createdAt, modifiedAt, contents, newFile);
	}

	public @Nullable Path file() {
		return file;
	}

	public UUID id() {
		return id;
	}

	public String name() {
		return name;
	}

	public long createdAt() {
		return createdAt;
	}

	public long modifiedAt() {
		return modifiedAt;
	}

	public Contents contents() {
		return contents;
	}

	public Map<BlockPos, PrefabBlock> blocks() {
		return contents.blocks();
	}

	/** Saved data of item frames, paintings, armor stands and displays. */
	public List<CompoundTag> entities() {
		return contents.entities();
	}

	public int blockCount() {
		return contents.blocks().size();
	}

	public boolean isEmpty() {
		return contents.isEmpty();
	}

	/** Width (X) × height (Y) × depth (Z) of the bounding box, or zeros when empty. */
	public int[] size() {
		Map<BlockPos, PrefabBlock> blocks = contents.blocks();
		if (blocks.isEmpty()) {
			return new int[] {0, 0, 0};
		}
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		int maxZ = Integer.MIN_VALUE;
		for (BlockPos pos : blocks.keySet()) {
			minX = Math.min(minX, pos.getX());
			minY = Math.min(minY, pos.getY());
			minZ = Math.min(minZ, pos.getZ());
			maxX = Math.max(maxX, pos.getX());
			maxY = Math.max(maxY, pos.getY());
			maxZ = Math.max(maxZ, pos.getZ());
		}
		return new int[] {maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1};
	}

	/**
	 * Blocks are written against a palette of block states, so a build made of a few
	 * materials stays small on disk no matter how many blocks it has.
	 */
	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putInt("version", FORMAT_VERSION);
		// Which Minecraft wrote the block states and entity data, so a later one can upgrade them.
		NbtUtils.addCurrentDataVersion(tag);
		tag.putString("id", id.toString());
		tag.putString("name", name);
		tag.putLong("createdAt", createdAt);
		tag.putLong("modifiedAt", modifiedAt);
		tag.putString("anchorFacing", ANCHOR_FACING);

		Map<BlockState, Integer> paletteIndex = new HashMap<>();
		ListTag palette = new ListTag();
		ListTag blockList = new ListTag();
		for (Map.Entry<BlockPos, PrefabBlock> entry : contents.blocks().entrySet()) {
			BlockState state = entry.getValue().state();
			Integer index = paletteIndex.get(state);
			if (index == null) {
				index = palette.size();
				paletteIndex.put(state, index);
				palette.add(NbtUtils.writeBlockState(state));
			}
			BlockPos pos = entry.getKey();
			CompoundTag blockTag = new CompoundTag();
			blockTag.putInt("x", pos.getX());
			blockTag.putInt("y", pos.getY());
			blockTag.putInt("z", pos.getZ());
			blockTag.putInt("s", index);
			CompoundTag be = entry.getValue().blockEntity();
			if (be != null) {
				blockTag.put("be", be.copy());
			}
			blockList.add(blockTag);
		}
		tag.put("palette", palette);
		tag.put("blocks", blockList);
		if (!contents.entities().isEmpty()) {
			ListTag entityList = new ListTag();
			contents.entities().forEach(entity -> entityList.add(entity.copy()));
			tag.put("entities", entityList);
		}
		return tag;
	}

	/** @throws IllegalArgumentException if it isn't a prefab, or one this version can't use */
	public static Prefab load(CompoundTag tag) {
		// Structures and many other things are kept in files of the same kind.
		if (!tag.contains("anchorFacing") || !tag.contains("palette") || !tag.contains("blocks")) {
			throw new IllegalArgumentException("Not a prefab");
		}
		int version = tag.getIntOr("version", 1);
		if (version > FORMAT_VERSION) {
			throw new IllegalArgumentException("Made with a newer version of the mod (format " + version + ")");
		}
		UUID id;
		try {
			id = UUID.fromString(tag.getStringOr("id", ""));
		} catch (IllegalArgumentException e) {
			id = UUID.randomUUID();
		}
		String name = tag.getStringOr("name", UNTITLED);
		long createdAt = tag.getLongOr("createdAt", System.currentTimeMillis());
		long modifiedAt = tag.getLongOr("modifiedAt", createdAt);

		ListTag paletteTag = tag.getListOrEmpty("palette");
		List<BlockState> palette = new ArrayList<>(paletteTag.size());
		for (int i = 0; i < paletteTag.size(); i++) {
			palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, paletteTag.getCompoundOrEmpty(i)));
		}

		Map<BlockPos, PrefabBlock> blocks = new LinkedHashMap<>();
		ListTag blockList = tag.getListOrEmpty("blocks");
		for (int i = 0; i < blockList.size(); i++) {
			CompoundTag blockTag = blockList.getCompoundOrEmpty(i);
			int index = blockTag.getIntOr("s", -1);
			if (index < 0 || index >= palette.size()) {
				continue;
			}
			BlockState state = palette.get(index);
			if (state.isAir()) {
				continue;
			}
			BlockPos pos = new BlockPos(
				blockTag.getIntOr("x", 0),
				blockTag.getIntOr("y", 0),
				blockTag.getIntOr("z", 0)
			);
			if (isTooFar(pos.getX()) || isTooFar(pos.getY()) || isTooFar(pos.getZ())) {
				throw new IllegalArgumentException("Block too far away: " + pos);
			}
			CompoundTag be = blockTag.contains("be") ? blockTag.getCompoundOrEmpty("be") : null;
			blocks.put(pos, new PrefabBlock(state, be));
		}
		List<CompoundTag> entities = new ArrayList<>();
		ListTag entityList = tag.getListOrEmpty("entities");
		for (int i = 0; i < entityList.size(); i++) {
			CompoundTag entity = entityList.getCompoundOrEmpty(i);
			if (isBuildEntity(entity)) {
				entities.add(entity.copy());
			}
		}
		return new Prefab(id, name, createdAt, modifiedAt, new Contents(blocks, entities));
	}

	private static boolean isTooFar(int coordinate) {
		return coordinate < -MAX_DISTANCE || coordinate > MAX_DISTANCE;
	}

	/** Only these are ever saved, so anything else was put in by hand. */
	private static boolean isBuildEntity(CompoundTag entity) {
		Identifier type = Identifier.tryParse(entity.getStringOr("id", ""));
		return type != null && BuiltInRegistries.ENTITY_TYPE.getOptional(type)
			.filter((EntityType<?> found) -> ImaginedEntities.isTrackedType(found)).isPresent();
	}
}
