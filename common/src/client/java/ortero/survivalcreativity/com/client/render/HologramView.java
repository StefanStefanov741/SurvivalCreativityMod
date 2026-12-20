package ortero.survivalcreativity.com.client.render;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.HologramSettings;
import ortero.survivalcreativity.com.client.imagination.Imagination;
import ortero.survivalcreativity.com.client.imagination.ImaginationManager;
import ortero.survivalcreativity.com.client.prefab.PrefabPlacement;

/**
 * The hologram to draw and where: one of this world at its own spot, or a prefab being placed,
 * {@code offset} from where its positions say.
 */
record HologramView(
	Imagination imagination,
	List<ImaginationManager.GhostEntity> entities,
	BlockPos offset,
	boolean placing
) {
	/** A prefab being placed takes the place of the shown hologram meanwhile. */
	static @Nullable HologramView current(Minecraft client) {
		PrefabPlacement placement = PrefabPlacement.INSTANCE;
		PrefabPlacement.Turned turned = placement.update(client);
		if (turned != null) {
			return new HologramView(turned.imagination(), turned.entities(), placement.origin(), true);
		}
		ImaginationManager manager = ImaginationManager.INSTANCE;
		if (!manager.isPreviewing() || manager.preview() == null) {
			return null;
		}
		return new HologramView(manager.preview(), manager.ghostEntities(), BlockPos.ZERO, false);
	}

	BlockPos inWorld(BlockPos pos) {
		return placing ? pos.offset(offset) : pos;
	}

	@Nullable BlockChange change(BlockPos inWorld) {
		return imagination.get(placing ? inWorld.subtract(offset) : inWorld);
	}

	/** Already built, going by what the player did while the hologram was shown. */
	boolean isSuppressed(BlockPos inWorld) {
		return !placing && ImaginationManager.INSTANCE.isSuppressed(inWorld);
	}

	// The view settings are about the hologram being built, not one still looking for its place.

	boolean isInSlice(BlockPos inWorld) {
		return placing || HologramSettings.isInSlice(inWorld);
	}

	boolean isInSlice(Vec3 inWorld) {
		return placing || HologramSettings.isInSlice(inWorld);
	}

	boolean hidePlacements() {
		return !placing && HologramSettings.hidePlacements();
	}

	boolean hideBreaks() {
		return !placing && HologramSettings.hideBreaks();
	}
}
