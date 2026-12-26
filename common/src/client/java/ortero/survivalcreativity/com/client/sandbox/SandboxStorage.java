package ortero.survivalcreativity.com.client.sandbox;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelStorageSource;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/** Throwaway folders for private worlds: one per session, deleted when it ends. */
final class SandboxStorage {
	private static final String FOLDER_PREFIX = "session-";
	private static final Pattern FOLDER_NAME = Pattern.compile(
		Pattern.quote(FOLDER_PREFIX) + "\\p{XDigit}{8}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{12}");
	private static boolean purged;

	private SandboxStorage() {
	}

	static Folder create(Minecraft client) throws IOException {
		Path gameDirectory = client.gameDirectory.toPath();
		Path root = gameDirectory.resolve("survivalcreativitymod").resolve(".private-worlds");
		Files.createDirectories(root);
		if (!purged) {
			purged = true;
			purgeLeftovers(root);
			OtherMods.worldFolders(gameDirectory).forEach(SandboxStorage::purgeLeftovers);
		}
		String id = FOLDER_PREFIX + UUID.randomUUID();
		LevelStorageSource source = LevelStorageSource.createDefault(root);
		return new Folder(source.createAccess(id), root.resolve(id));
	}

	/**
	 * A crash or a killed game can leave folders behind, and other mods keep their own for every
	 * world they see; only ever touches folders named like ours.
	 */
	private static void purgeLeftovers(Path root) {
		if (!Files.isDirectory(root)) {
			return;
		}
		try (Stream<Path> entries = Files.list(root)) {
			List<Path> leftovers = entries
				.filter(path -> FOLDER_NAME.matcher(path.getFileName().toString()).matches() && Files.isDirectory(path))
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
