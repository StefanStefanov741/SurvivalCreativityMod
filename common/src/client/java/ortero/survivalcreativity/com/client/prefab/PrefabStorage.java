package ortero.survivalcreativity.com.client.prefab;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/**
 * Prefabs are personal blueprints, so they live in one folder shared by every world and
 * server: {@code <game dir>/survivalcreativitymod/prefabs/<id>.nbt}.
 */
public final class PrefabStorage {
	public static final int MAX_NAME_LENGTH = 48;
	private static final String EXTENSION = ".nbt";

	private PrefabStorage() {
	}

	public static Path dir(Minecraft client) {
		return client.gameDirectory.toPath().resolve(SurvivalCreativityMod.MOD_ID).resolve("prefabs");
	}

	/** All readable prefabs, most recently changed first. Unreadable files are logged and skipped. */
	public static List<Prefab> loadAll(Minecraft client) {
		Path dir = dir(client);
		List<Prefab> result = new ArrayList<>();
		if (!Files.isDirectory(dir)) {
			return result;
		}
		try (Stream<Path> stream = Files.list(dir)) {
			stream.filter(path -> path.getFileName().toString().endsWith(EXTENSION)).forEach(path -> {
				try {
					CompoundTag tag = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
					result.add(Prefab.load(tag));
				} catch (Exception e) {
					SurvivalCreativityMod.LOGGER.error("Failed to read prefab {}", path, e);
				}
			});
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to list prefabs", e);
		}
		result.sort(Comparator.comparingLong(Prefab::modifiedAt).reversed());
		return result;
	}

	/** Writes to a temp file first, so a crash mid-save never leaves a half-written prefab. */
	public static void save(Minecraft client, Prefab prefab) throws IOException {
		Path dir = dir(client);
		Files.createDirectories(dir);
		Path file = dir.resolve(prefab.id() + EXTENSION);
		Path temp = dir.resolve(prefab.id() + EXTENSION + ".tmp");
		NbtIo.writeCompressed(prefab.save(), temp);
		try {
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	public static void delete(Minecraft client, UUID id) throws IOException {
		Files.deleteIfExists(dir(client).resolve(id + EXTENSION));
	}

	/** Case- and surrounding-space-insensitive key, so "House" and " house " count as the same name. */
	public static String nameKey(String name) {
		return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
	}

	/** Name keys of every saved prefab, optionally ignoring one (the prefab being renamed/overwritten). */
	public static Set<String> takenNameKeys(Minecraft client, @Nullable UUID except) {
		Set<String> keys = new HashSet<>();
		for (Prefab prefab : loadAll(client)) {
			if (except == null || !prefab.id().equals(except)) {
				keys.add(nameKey(prefab.name()));
			}
		}
		return keys;
	}

	/** {@code base}, or {@code base 2}, {@code base 3}, … — the first one no prefab uses yet. */
	public static String uniqueName(String base, Set<String> takenKeys) {
		String trimmed = base.trim();
		if (trimmed.length() > MAX_NAME_LENGTH) {
			trimmed = trimmed.substring(0, MAX_NAME_LENGTH).trim();
		}
		if (!takenKeys.contains(nameKey(trimmed))) {
			return trimmed;
		}
		for (int i = 2; ; i++) {
			String suffix = " " + i;
			String stem = trimmed.length() + suffix.length() > MAX_NAME_LENGTH
				? trimmed.substring(0, MAX_NAME_LENGTH - suffix.length()).trim()
				: trimmed;
			String candidate = stem + suffix;
			if (!takenKeys.contains(nameKey(candidate))) {
				return candidate;
			}
		}
	}
}
