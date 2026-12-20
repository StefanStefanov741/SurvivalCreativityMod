package ortero.survivalcreativity.com.client.prefab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;

import ortero.survivalcreativity.com.client.imagination.Imagination;
import ortero.survivalcreativity.com.client.imagination.ImaginationStorage;

/**
 * Turns saved holograms into prefabs. Only what a hologram adds comes along; a block that has
 * to be broken belongs to the place the hologram was made for.
 */
public final class HologramPrefabs {
	private HologramPrefabs() {
	}

	/** Whether any hologram of this world has something to build a prefab from. */
	public static boolean anyUsable(Minecraft client) {
		return client.level != null && ImaginationStorage.loadAll(client, client.level).stream().anyMatch(HologramPrefabs::isUsable);
	}

	/**
	 * This world's holograms as prefabs (not saved anywhere), turned so that the side the player
	 * is looking at now is the side they will see when placing the prefab.
	 */
	public static List<Prefab> loadAll(Minecraft client) {
		List<Prefab> result = new ArrayList<>();
		if (client.level == null || client.player == null) {
			return result;
		}
		Direction facing = client.player.getDirection();
		for (Imagination hologram : ImaginationStorage.loadAll(client, client.level)) {
			if (isUsable(hologram)) {
				Prefab.Contents contents = contentsOf(hologram, facing);
				// The "modified" time tells versions of a build apart; here its contents do.
				result.add(new Prefab(hologram.id(), hologram.name(), hologram.createdAt(), contents.hashCode(), contents));
			}
		}
		return result;
	}

	/** Whether the sky world is large enough for all of it. */
	static boolean fits(Prefab hologram) {
		return fits(hologram.contents());
	}

	static boolean fits(Prefab.Contents contents) {
		PrefabTransform.Bounds bounds = PrefabTransform.bounds(contents);
		return bounds != null && PrefabSkyWorld.AREA.contains(bounds);
	}

	private static boolean isUsable(Imagination hologram) {
		return hologram.changes().values().stream().anyMatch(change -> change.placement() && !change.imaginedState().isAir())
			|| hologram.entityChanges().values().stream().anyMatch(change -> change.placement());
	}

	private static Prefab.Contents contentsOf(Imagination hologram, Direction facing) {
		Map<BlockPos, Prefab.PrefabBlock> blocks = new LinkedHashMap<>();
		hologram.changes().forEach((pos, change) -> {
			if (change.placement() && !change.imaginedState().isAir()) {
				blocks.put(pos, new Prefab.PrefabBlock(change.imaginedState(), change.imaginedBlockEntity()));
			}
		});
		List<CompoundTag> entities = new ArrayList<>();
		hologram.entityChanges().values().forEach(change -> {
			if (change.placement()) {
				entities.add(PrefabSkyWorld.withoutNoise(change.data()));
			}
		});
		return inFrontOfFigure(new Prefab.Contents(blocks, entities), facing);
	}

	/**
	 * A build from the player's world, wherever it is, as a prefab: turned so that the side seen
	 * while facing {@code facing} is its front, and set in front of the green figure.
	 */
	static Prefab.Contents inFrontOfFigure(Prefab.Contents contents, Direction facing) {
		Prefab.Contents turned = PrefabTransform.rotate(contents, PrefabTransform.toSouthFrom(facing));
		return PrefabTransform.move(turned, onPlatform(PrefabTransform.bounds(turned)));
	}

	/**
	 * Puts the build on the platform: centred, its lowest layer at the height the player stands,
	 * its front right before them. One that reaches past the edge of the sky world moves back
	 * as far as needed.
	 */
	private static Vec3i onPlatform(PrefabTransform.@Nullable Bounds bounds) {
		if (bounds == null) {
			return Vec3i.ZERO;
		}
		int x = -Math.floorDiv(bounds.minX() + bounds.maxX(), 2);
		int y = Math.min(-bounds.minY(), PrefabSkyWorld.AREA.maxY() - bounds.maxY());
		int z = Math.min(1 - bounds.minZ(), PrefabSkyWorld.AREA.maxZ() - bounds.maxZ());
		return new Vec3i(x, y, z);
	}
}
