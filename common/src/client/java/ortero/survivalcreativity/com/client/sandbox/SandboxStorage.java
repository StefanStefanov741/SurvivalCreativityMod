package ortero.survivalcreativity.com.client.sandbox;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelStorageSource;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/** Throwaway folders for private worlds: one per session, deleted when it ends. */
final class SandboxStorage {
	private static final String FOLDER_PREFIX = "session-";
	private static boolean purged;

	private SandboxStorage() {
	}

	static Folder create(Minecraft client) throws IOException {
		Path root = client.gameDirectory.toPath().resolve("survivalcreativitymod").resolve(".private-worlds");
		Files.createDirectories(root);
		if (!purged) {
			purged = true;
			purgeLeftovers(root);
		}
		String id = FOLDER_PREFIX + UUID.randomUUID();
		LevelStorageSource source = LevelStorageSource.createDefault(root);
		return new Folder(source.createAccess(id), root.resolve(id));
	}

	/** A crash or a killed game can leave folders behind; only ever touches our own naming. */
	private static void purgeLeftovers(Path root) {
		try (Stream<Path> entries = Files.list(root)) {
			List<Path> leftovers = entries
				.filter(path -> path.getFileName().toString().startsWith(FOLDER_PREFIX) && Files.isDirectory(path))
				.filter(path -> !isInUse(path))
				.toList();
			leftovers.forEach(SandboxStorage::deleteRecursively);
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.debug("Could not look for leftover private worlds", e);
		}
	}

	/** Another running copy of the game may have a session open in the same folder. */
	private static boolean isInUse(Path directory) {
		try {
			return DirectoryLock.isLocked(directory);
		} catch (IOException e) {
			return true;
		}
	}

	private static void deleteRecursively(Path directory) {
		try {
			Files.walkFileTree(directory, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
					Files.deleteIfExists(file);
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
					Files.deleteIfExists(dir);
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (IOException e) {
			// Still in use by another running game, or locked by a virus scanner: next start retries.
			SurvivalCreativityMod.LOGGER.debug("Could not delete temporary folder {}", directory, e);
		}
	}

	record Folder(LevelStorageSource.LevelStorageAccess access, Path path) {
		void close() {
			try {
				access.close();
			} catch (IOException e) {
				SurvivalCreativityMod.LOGGER.debug("Could not release private world folder", e);
			}
		}

		void delete() {
			close();
			deleteRecursively(path);
		}
	}
}
