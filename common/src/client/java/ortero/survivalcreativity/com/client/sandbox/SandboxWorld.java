package ortero.survivalcreativity.com.client.sandbox;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;

/** Describes the world a private server should host. Implemented once per feature. */
public interface SandboxWorld {
	/** Shown in logs and as the (never saved) world name. */
	String name();

	/** Looked up in the private server's own registries. */
	Holder<DimensionType> dimensionType(HolderLookup.Provider registries);

	/**
	 * A dimension type the private server doesn't know, to use instead of {@link #dimensionType}.
	 * Null if that one is right.
	 */
	default @Nullable DimensionType customDimensionType(HolderLookup.Provider registries) {
		return null;
	}

	/** What chunks contain before anyone touches them. May run on a worker thread. */
	SandboxGenerator generator(HolderLookup.Provider registries);

	/** Superflat worlds have no dark sky near their bottom. */
	boolean isFlat();

	/** World spawn, used if the player ever respawns. */
	BlockPos spawnPos();

	float spawnYaw();

	/** Saved-player data (see {@link SandboxPlayerData}) the player joins with. Asked for after {@link #prepare}. */
	CompoundTag playerData();

	/** Final setup on the private server's thread, before the player joins. */
	void prepare(SandboxServer server, ServerLevel level);

	/** A block changed or an entity appeared at {@code pos}. Server thread. */
	default void onChanged(ServerLevel level, BlockPos pos) {
	}
}
