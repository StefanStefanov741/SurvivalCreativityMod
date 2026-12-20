package ortero.survivalcreativity.com.client.imagination;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/**
 * Holograms saved before {@link EditTracker} existed also contain what the world did by itself
 * while the player was building, up to tens of thousands of blocks far away from anything they
 * touched. This takes it out again when one is loaded.
 *
 * <p>Nobody wrote down which changes those are, so it goes by looks: a group of touching changes
 * goes if the player never touched any of it and all of it is something nature does.
 */
final class HologramCleanup {
	private HologramCleanup() {
	}

	/** Leaves keep count of how far the nearest log is. That is bookkeeping, not building. */
	static boolean isLeafBookkeeping(BlockChange change) {
		BlockState before = change.originalState();
		BlockState after = change.imaginedState();
		return change.placement()
			&& after.getBlock() instanceof LeavesBlock
			&& before.is(after.getBlock())
			&& before.setValue(LeavesBlock.DISTANCE, 1).equals(after.setValue(LeavesBlock.DISTANCE, 1));
	}

	static void clean(Imagination hologram) {
		Set<BlockPos> touched = hologram.playerEditedPositions();
		if (hologram.isOnlyEdits() || touched == null || touched.isEmpty()) {
			return;
		}
		Map<BlockPos, BlockChange> changes = new LinkedHashMap<>(hologram.changes());
		changes.values().removeIf(HologramCleanup::isLeafBookkeeping);

		Set<BlockPos> kept = new HashSet<>();
		Deque<BlockPos> open = new ArrayDeque<>();
		changes.forEach((pos, change) -> {
			if ((touched.contains(pos) || !isNatural(pos, change, changes)) && kept.add(pos)) {
				open.add(pos);
			}
		});
		while (!open.isEmpty()) {
			BlockPos pos = open.remove();
			for (BlockPos neighbour : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				if (changes.containsKey(neighbour) && !kept.contains(neighbour)) {
					BlockPos found = neighbour.immutable();
					kept.add(found);
					open.add(found);
				}
			}
		}
		// Anything hanging or standing far away was there before and only came into view.
		for (EntityChange change : List.copyOf(hologram.entityChanges().values())) {
			BlockPos pos = change.data().read("Pos", Vec3.CODEC).map(BlockPos::containing).orElse(null);
			if (pos != null && touched.stream().noneMatch(edit -> edit.distChessboard(pos) <= WorldSnapshot.DEFAULT_RADIUS)) {
				hologram.removeEntity(change.uuid());
			}
		}

		int before = hologram.changes().size();
		if (kept.isEmpty() || kept.size() == before) {
			return;
		}
		for (BlockPos pos : Set.copyOf(hologram.changes().keySet())) {
			if (!kept.contains(pos)) {
				hologram.remove(pos);
			}
		}
		SurvivalCreativityMod.LOGGER.info("Hologram \"{}\": left out {} of {} changes the world made by itself",
			hologram.name(), before - kept.size(), before);
	}

	private static boolean isNatural(BlockPos pos, BlockChange change, Map<BlockPos, BlockChange> changes) {
		BlockState before = change.originalState();
		BlockState after = change.imaginedState();
		if (!change.placement() || after.isAir()) {
			return isNature(before);
		}
		return isNature(after)
			// The same block in another state, like a fence joining up with the one next to it.
			|| before.is(after.getBlock())
			|| after.is(Blocks.DIRT) && before.isRandomlyTicking()
			|| isMadeByFluids(after) && isAtFluid(pos, changes);
	}

	private static boolean isNature(BlockState state) {
		Block block = state.getBlock();
		return state.isRandomlyTicking()
			|| block instanceof LiquidBlock
			|| block instanceof BubbleColumnBlock
			|| block instanceof BaseFireBlock
			|| block instanceof FallingBlock
			|| block instanceof LeavesBlock
			|| block instanceof VegetationBlock
			|| block instanceof GrowingPlantBlock
			|| block instanceof MultifaceBlock
			|| block instanceof AmethystClusterBlock;
	}

	/** What water and lava turn into where they meet. */
	private static boolean isMadeByFluids(BlockState state) {
		return state.is(Blocks.COBBLESTONE) || state.is(Blocks.STONE) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.BASALT);
	}

	private static boolean isAtFluid(BlockPos pos, Map<BlockPos, BlockChange> changes) {
		if (!changes.get(pos).originalState().getFluidState().isEmpty()) {
			return true;
		}
		for (Direction direction : Direction.values()) {
			BlockChange next = changes.get(pos.relative(direction));
			if (next != null && (next.imaginedState().liquid() || next.originalState().liquid())) {
				return true;
			}
		}
		return false;
	}
}
