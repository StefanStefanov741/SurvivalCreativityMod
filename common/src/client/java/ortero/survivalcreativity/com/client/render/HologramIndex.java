package ortero.survivalcreativity.com.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.client.imagination.BlockChange;
import ortero.survivalcreativity.com.client.imagination.Imagination;

/**
 * Finds the part of a hologram near the camera without going through all of it every frame,
 * which can be many times larger than what is in view.
 */
final class HologramIndex {
	private static @Nullable HologramIndex current;

	private final Imagination hologram;
	private final int size;
	private final Long2ObjectMap<List<Map.Entry<BlockPos, BlockChange>>> sections = new Long2ObjectOpenHashMap<>();

	private HologramIndex(Imagination hologram) {
		this.hologram = hologram;
		this.size = hologram.changes().size();
		hologram.changes().forEach((pos, change) ->
			sections.computeIfAbsent(SectionPos.asLong(pos), key -> new ArrayList<>()).add(Map.entry(pos, change)));
	}

	static HologramIndex of(Imagination hologram) {
		HologramIndex index = current;
		if (index == null || index.hologram != hologram || index.size != hologram.changes().size()) {
			index = new HologramIndex(hologram);
			current = index;
		}
		return index;
	}

	/** At least every change within {@code distance} of {@code centre}, as the hologram's positions count. */
	void forEachNear(Vec3 centre, double distance, Consumer<Map.Entry<BlockPos, BlockChange>> action) {
		int minX = SectionPos.blockToSectionCoord(centre.x - distance);
		int minY = SectionPos.blockToSectionCoord(centre.y - distance);
		int minZ = SectionPos.blockToSectionCoord(centre.z - distance);
		int maxX = SectionPos.blockToSectionCoord(centre.x + distance);
		int maxY = SectionPos.blockToSectionCoord(centre.y + distance);
		int maxZ = SectionPos.blockToSectionCoord(centre.z + distance);
		for (var section : sections.long2ObjectEntrySet()) {
			long key = section.getLongKey();
			int x = SectionPos.x(key);
			int y = SectionPos.y(key);
			int z = SectionPos.z(key);
			if (x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ) {
				section.getValue().forEach(action);
			}
		}
	}
}
