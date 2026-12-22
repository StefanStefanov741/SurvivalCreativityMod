package ortero.survivalcreativity.com.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

	/** The hologram's changes by section of its own positions ({@link SectionPos#asLong}). */
	Long2ObjectMap<List<Map.Entry<BlockPos, BlockChange>>> sections() {
		return sections;
	}

	/** From {@code point} to the nearest point of the section {@code key}, in the hologram's own positions. */
	static double distanceToSection(long key, Vec3 point) {
		double minX = SectionPos.sectionToBlockCoord(SectionPos.x(key));
		double minY = SectionPos.sectionToBlockCoord(SectionPos.y(key));
		double minZ = SectionPos.sectionToBlockCoord(SectionPos.z(key));
		double dx = Math.max(0, Math.max(minX - point.x, point.x - (minX + 16)));
		double dy = Math.max(0, Math.max(minY - point.y, point.y - (minY + 16)));
		double dz = Math.max(0, Math.max(minZ - point.z, point.z - (minZ + 16)));
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}
}
