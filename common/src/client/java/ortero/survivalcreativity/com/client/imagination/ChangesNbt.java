package ortero.survivalcreativity.com.client.imagination;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How a hologram's blocks are written to disk. Each kind of block is described once and the rest
 * is plain numbers, as a hologram can have a million blocks.
 */
final class ChangesNbt {
	/** In place of an imagined block: the original one is removed. */
	private static final int REMOVED = -1;

	private ChangesNbt() {
	}

	static CompoundTag save(Map<BlockPos, BlockChange> changes) {
		ListTag palette = new ListTag();
		Map<BlockState, Integer> indices = new IdentityHashMap<>();
		int[] imagined = new int[changes.size()];
		int[] original = new int[changes.size()];
		ListTag blockEntities = new ListTag();
		int i = 0;
		for (BlockChange change : changes.values()) {
			imagined[i] = change.placement() ? index(change.imaginedState(), palette, indices) : REMOVED;
			original[i] = index(change.originalState(), palette, indices);
			if (change.imaginedBlockEntity() != null || change.originalBlockEntity() != null) {
				CompoundTag entry = new CompoundTag();
				entry.putInt("index", i);
				if (change.imaginedBlockEntity() != null) {
					entry.put("imagined", change.imaginedBlockEntity());
				}
				if (change.originalBlockEntity() != null) {
					entry.put("original", change.originalBlockEntity());
				}
				blockEntities.add(entry);
			}
			i++;
		}
		CompoundTag tag = new CompoundTag();
		// Which Minecraft wrote this, so a later one can upgrade it.
		NbtUtils.addCurrentDataVersion(tag);
		tag.put("palette", palette);
		tag.putIntArray("positions", savePositions(changes.keySet()));
		tag.putIntArray("imagined", imagined);
		tag.putIntArray("original", original);
		tag.put("blockEntities", blockEntities);
		return tag;
	}

	private static int index(BlockState state, ListTag palette, Map<BlockState, Integer> indices) {
		return indices.computeIfAbsent(state, key -> {
			palette.add(NbtUtils.writeBlockState(key));
			return palette.size() - 1;
		});
	}

	static Map<BlockPos, BlockChange> load(CompoundTag tag, HolderGetter<Block> blocks) {
		ListTag paletteTag = tag.getListOrEmpty("palette");
		BlockState[] palette = new BlockState[paletteTag.size()];
		for (int i = 0; i < palette.length; i++) {
			palette[i] = NbtUtils.readBlockState(blocks, paletteTag.getCompoundOrEmpty(i));
		}
		int[] imagined = tag.getIntArray("imagined").orElse(new int[0]);
		int[] original = tag.getIntArray("original").orElse(new int[0]);
		CompoundTag[] blockEntities = new CompoundTag[imagined.length];
		ListTag blockEntitiesTag = tag.getListOrEmpty("blockEntities");
		for (int i = 0; i < blockEntitiesTag.size(); i++) {
			CompoundTag entry = blockEntitiesTag.getCompoundOrEmpty(i);
			int index = entry.getIntOr("index", -1);
			if (index >= 0 && index < blockEntities.length) {
				blockEntities[index] = entry;
			}
		}
		Map<BlockPos, BlockChange> changes = new LinkedHashMap<>();
		int i = 0;
		for (BlockPos pos : loadPositions(tag.getIntArray("positions").orElse(new int[0]))) {
			if (i >= imagined.length || i >= original.length) {
				break;
			}
			BlockState before = state(palette, original[i]);
			CompoundTag entry = blockEntities[i];
			CompoundTag beforeEntity = entry == null ? null : entry.getCompound("original").orElse(null);
			changes.put(pos, imagined[i] == REMOVED
				? BlockChange.remove(before, beforeEntity)
				: BlockChange.place(state(palette, imagined[i]), before,
					entry == null ? null : entry.getCompound("imagined").orElse(null), beforeEntity));
			i++;
		}
		return changes;
	}

	private static BlockState state(BlockState[] palette, int index) {
		return index >= 0 && index < palette.length ? palette[index] : Blocks.AIR.defaultBlockState();
	}

	static int[] savePositions(Collection<BlockPos> positions) {
		int[] values = new int[positions.size() * 3];
		int i = 0;
		for (BlockPos pos : positions) {
			values[i++] = pos.getX();
			values[i++] = pos.getY();
			values[i++] = pos.getZ();
		}
		return values;
	}

	static Set<BlockPos> loadPositions(int[] values) {
		Set<BlockPos> positions = new LinkedHashSet<>();
		for (int i = 0; i + 2 < values.length; i += 3) {
			positions.add(new BlockPos(values[i], values[i + 1], values[i + 2]));
		}
		return positions;
	}
}
