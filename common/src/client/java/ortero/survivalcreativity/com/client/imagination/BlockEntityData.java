package ortero.survivalcreativity.com.client.imagination;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;

import org.jetbrains.annotations.Nullable;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/** Saved contents of chests, signs and the like, put back. */
public final class BlockEntityData {
	private BlockEntityData() {
	}

	/** Loads {@code data} into the block entity at {@code pos}, if there are both; a failure is logged and skipped. */
	public static void load(Level level, BlockPos pos, @Nullable CompoundTag data) {
		if (data == null) {
			return;
		}
		BlockEntity blockEntity = level.getBlockEntity(pos);
		if (blockEntity == null) {
			return;
		}
		try {
			blockEntity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
			blockEntity.setChanged();
		} catch (RuntimeException e) {
			SurvivalCreativityMod.LOGGER.warn("Failed to restore the block entity at {}", pos, e);
		}
	}
}
