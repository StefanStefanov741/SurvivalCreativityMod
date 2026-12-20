package ortero.survivalcreativity.com.client.imagination;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Tells what the player built while imagining from what the world did by itself meanwhile:
 * leaves and water updating in chunks that were just loaded, plants growing or dying, fires
 * burning out. A hologram is only about the former.
 *
 * <p>Whatever happens outside of the world's own tick is the player's doing: their packets and
 * commands. Within the tick a change is theirs if what caused it was — a scheduled tick, piston,
 * machine or entity that came from an earlier edit — so a door's other half, flowing water, falling
 * sand or a growing tree still count.
 */
public final class EditTracker {
	public static final EditTracker INSTANCE = new EditTracker();

	/** Implemented by every {@link ServerLevel}. */
	public interface TrackedLevel {
		/** The world is doing something of its own accord right now. */
		boolean survivalcreativity$isBackground();

		void survivalcreativity$setBackground(boolean background);
	}

	private volatile boolean recording;
	private final Set<BlockPos> edited = ConcurrentHashMap.newKeySet();
	/** Places where something the player started is still going to happen. */
	private final Set<BlockPos> pending = ConcurrentHashMap.newKeySet();
	private final Set<UUID> entities = ConcurrentHashMap.newKeySet();

	private EditTracker() {
	}

	public void begin() {
		clear();
		recording = true;
	}

	public void end() {
		recording = false;
		clear();
	}

	private void clear() {
		edited.clear();
		pending.clear();
		entities.clear();
	}

	/** Whether the block there is, at least in part, the player's doing. */
	public boolean isEdited(BlockPos pos) {
		return edited.contains(pos);
	}

	// —— What happens in the world ——

	private boolean isPlayersDoing(Level level) {
		return recording && level instanceof TrackedLevel tracked && !tracked.survivalcreativity$isBackground();
	}

	public void onBlockChanged(Level level, BlockPos pos) {
		if (isPlayersDoing(level)) {
			edited.add(pos.immutable());
		}
	}

	/** A block tick, fluid tick or block event was scheduled. */
	public void onScheduled(Level level, BlockPos pos) {
		if (isPlayersDoing(level)) {
			pending.add(pos.immutable());
		}
	}

	public void onEntityAdded(Level level, Entity entity) {
		if (isPlayersDoing(level)) {
			entities.add(entity.getUUID());
		}
	}

	/** For something about to happen at {@code pos} during the world's tick. */
	public boolean isBackground(BlockPos pos) {
		return !recording || !edited.contains(pos) && !pending.contains(pos);
	}

	public boolean isBackground(Entity entity) {
		return !recording || !(entity instanceof Player) && !entities.contains(entity.getUUID());
	}
}
