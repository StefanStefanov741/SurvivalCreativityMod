package ortero.survivalcreativity.com.client.prefab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Moves and turns builds. Works on the saved form alone, so it needs no world and the result
 * can be shown, placed or saved alike.
 */
public final class PrefabTransform {
	private PrefabTransform() {
	}

	/** The turn that makes something facing south face {@code direction}. */
	public static Rotation fromSouthTo(Direction direction) {
		return switch (direction) {
			case WEST -> Rotation.CLOCKWISE_90;
			case NORTH -> Rotation.CLOCKWISE_180;
			case EAST -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	/** The turn that makes something facing {@code direction} face south. */
	public static Rotation toSouthFrom(Direction direction) {
		return inverse(fromSouthTo(direction));
	}

	/** The turn that undoes {@code rotation}. */
	public static Rotation inverse(Rotation rotation) {
		return switch (rotation) {
			case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
			case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
			default -> rotation;
		};
	}

	/** The whole build, turned around the block at the origin (where the player stands). */
	public static Prefab.Contents rotate(Prefab.Contents contents, Rotation rotation) {
		if (rotation == Rotation.NONE) {
			return contents;
		}
		Map<BlockPos, Prefab.PrefabBlock> blocks = new LinkedHashMap<>();
		contents.blocks().forEach((pos, block) ->
			blocks.put(pos.rotate(rotation), new Prefab.PrefabBlock(block.state().rotate(rotation), block.blockEntity())));
		List<CompoundTag> entities = new ArrayList<>();
		contents.entities().forEach(tag -> entities.add(rotateEntity(tag, rotation)));
		return new Prefab.Contents(blocks, entities);
	}

	public static Prefab.Contents move(Prefab.Contents contents, Vec3i offset) {
		if (offset.equals(Vec3i.ZERO)) {
			return contents;
		}
		Map<BlockPos, Prefab.PrefabBlock> blocks = new LinkedHashMap<>();
		contents.blocks().forEach((pos, block) -> blocks.put(pos.offset(offset), block));
		List<CompoundTag> entities = new ArrayList<>();
		contents.entities().forEach(tag -> entities.add(moveEntity(tag, offset)));
		return new Prefab.Contents(blocks, entities);
	}

	/** Copy of saved entity data (and its passengers') moved by {@code offset}. */
	public static CompoundTag moveEntity(CompoundTag source, Vec3i offset) {
		CompoundTag tag = source.copy();
		tag.read("Pos", Vec3.CODEC).ifPresent(pos ->
			tag.store("Pos", Vec3.CODEC, pos.add(offset.getX(), offset.getY(), offset.getZ())));
		tag.read("block_pos", BlockPos.CODEC).ifPresent(pos ->
			tag.store("block_pos", BlockPos.CODEC, pos.offset(offset)));
		forPassengers(tag, passenger -> moveEntity(passenger, offset));
		return tag;
	}

	private static CompoundTag rotateEntity(CompoundTag source, Rotation rotation) {
		CompoundTag tag = source.copy();
		tag.read("Pos", Vec3.CODEC).ifPresent(pos ->
			tag.store("Pos", Vec3.CODEC, StructureTemplate.transform(pos, Mirror.NONE, rotation, BlockPos.ZERO)));
		tag.read("block_pos", BlockPos.CODEC).ifPresent(pos ->
			tag.store("block_pos", BlockPos.CODEC, pos.rotate(rotation)));
		tag.read("Rotation", Vec2.CODEC).ifPresent(angles ->
			tag.store("Rotation", Vec2.CODEC, new Vec2(angles.x + 90.0F * quarterTurns(rotation), angles.y)));
		// Paintings
		tag.read("facing", Direction.LEGACY_ID_CODEC_2D).ifPresent(facing ->
			tag.store("facing", Direction.LEGACY_ID_CODEC_2D, rotation.rotate(facing)));
		// Item frames
		tag.read("Facing", Direction.LEGACY_ID_CODEC).ifPresent(facing -> {
			if (facing.getAxis().isHorizontal()) {
				tag.store("Facing", Direction.LEGACY_ID_CODEC, rotation.rotate(facing));
			} else {
				rotateFlatFrame(tag, facing, rotation);
			}
		});
		forPassengers(tag, passenger -> rotateEntity(passenger, rotation));
		return tag;
	}

	/** An item frame on a floor or ceiling stays as it is; the item in it is what turns. */
	private static void rotateFlatFrame(CompoundTag tag, Direction facing, Rotation rotation) {
		boolean map = tag.getCompoundOrEmpty("Item").getCompoundOrEmpty("components").contains("minecraft:map_id");
		// Items turn in eighths, maps in quarters.
		int steps = quarterTurns(rotation) * (map ? 1 : 2);
		int turned = tag.getByteOr("ItemRotation", (byte) 0) + (facing == Direction.UP ? steps : -steps);
		tag.putByte("ItemRotation", (byte) Math.floorMod(turned, 8));
	}

	/** Clockwise, seen from above. */
	private static int quarterTurns(Rotation rotation) {
		return switch (rotation) {
			case NONE -> 0;
			case CLOCKWISE_90 -> 1;
			case CLOCKWISE_180 -> 2;
			case COUNTERCLOCKWISE_90 -> 3;
		};
	}

	private static void forPassengers(CompoundTag tag, UnaryOperator<CompoundTag> change) {
		ListTag passengers = tag.getListOrEmpty("Passengers");
		if (passengers.isEmpty()) {
			return;
		}
		ListTag changed = new ListTag();
		for (int i = 0; i < passengers.size(); i++) {
			changed.add(change.apply(passengers.getCompoundOrEmpty(i)));
		}
		tag.put("Passengers", changed);
	}

	/** Every position the build takes up, blocks and entities alike. Null if it is empty. */
	public static Bounds bounds(Prefab.Contents contents) {
		Bounds bounds = null;
		for (BlockPos pos : contents.blocks().keySet()) {
			bounds = Bounds.including(bounds, pos);
		}
		for (CompoundTag tag : contents.entities()) {
			BlockPos pos = tag.read("block_pos", BlockPos.CODEC)
				.or(() -> tag.read("Pos", Vec3.CODEC).map(BlockPos::containing))
				.orElse(null);
			if (pos != null) {
				bounds = Bounds.including(bounds, pos);
			}
		}
		return bounds;
	}

	/** Inclusive. */
	public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		/** The same box turned around the origin, like {@link #rotate} turns the build. */
		public Bounds rotate(Rotation rotation) {
			BlockPos min = new BlockPos(minX, minY, minZ).rotate(rotation);
			BlockPos max = new BlockPos(maxX, maxY, maxZ).rotate(rotation);
			return new Bounds(
				Math.min(min.getX(), max.getX()), minY, Math.min(min.getZ(), max.getZ()),
				Math.max(min.getX(), max.getX()), maxY, Math.max(min.getZ(), max.getZ()));
		}

		public boolean contains(Bounds other) {
			return other.minX >= minX && other.minY >= minY && other.minZ >= minZ
				&& other.maxX <= maxX && other.maxY <= maxY && other.maxZ <= maxZ;
		}

		private static Bounds including(Bounds bounds, BlockPos pos) {
			int x = pos.getX();
			int y = pos.getY();
			int z = pos.getZ();
			return bounds == null
				? new Bounds(x, y, z, x, y, z)
				: new Bounds(
					Math.min(bounds.minX, x), Math.min(bounds.minY, y), Math.min(bounds.minZ, z),
					Math.max(bounds.maxX, x), Math.max(bounds.maxY, y), Math.max(bounds.maxZ, z));
		}
	}
}
