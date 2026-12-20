package ortero.survivalcreativity.com.client.prefab;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.Blaze3D;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.FileUtil;
import net.minecraft.util.StringUtil;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/**
 * Prefabs are personal blueprints, so they live in one folder shared by every world and
 * server: {@code <game dir>/survivalcreativitymod/prefabs/<name>.nbt}.
 *
 * <p>The folder is the player's to use: files in it can be handed to others, renamed, copied and
 * removed, and files from others can be put in. So a prefab goes by the file it came from, and
 * what several files claim alike (a name, an id) is told apart while reading. Files that can't
 * be read are reported and left alone.
 */
public final class PrefabStorage {
	public static final int MAX_NAME_LENGTH = 48;
	private static final String EXTENSION = ".nbt";
	private static final String FORBIDDEN_IN_FILE_NAMES = "/\\<>:\"|?*`";
	/** What browsers and file managers add to a name that is in use: {@code House (1)}. */
	private static final Pattern COPY_NUMBER = Pattern.compile("[ _]*\\(\\d+\\)$");
	/** What {@link #uniqueName} adds to one: {@code House 2}. */
	private static final Pattern UNIQUE_NUMBER = Pattern.compile(" \\d+$");
	private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]+");
	/** What files were named before they were named after the prefab. */
	private static final Pattern ID = Pattern.compile("\\p{XDigit}{8}(-\\p{XDigit}{4}){3}-\\p{XDigit}{12}");

	/**
	 * What the folder holds.
	 *
	 * @param prefabs    most recently changed first
	 * @param unreadable names of files that aren't prefabs, or are damaged
	 */
	public record Folder(List<Prefab> prefabs, List<String> unreadable, Map<Path, Entry> entries) {
	}

	/** A file as it was when read. {@code prefab} is exactly what it says, null if unreadable. */
	private record Entry(Stamp stamp, @Nullable Prefab prefab) {
	}

	private record Stamp(long modified, long size) {
	}

	private record Named(Path file, Prefab prefab, String name) {
	}

	private PrefabStorage() {
	}

	public static Path dir(Minecraft client) {
		return client.gameDirectory.toPath().resolve(SurvivalCreativityMod.MOD_ID).resolve("prefabs");
	}

	/** Shows the folder in the system's file manager. */
	public static void openFolder(Minecraft client) throws IOException {
		Path dir = dir(client).toAbsolutePath();
		Files.createDirectories(dir);
		Blaze3D.openPath(dir);
	}

	// —— Reading ——

	/** All readable prefabs, most recently changed first. */
	public static List<Prefab> loadAll(Minecraft client) {
		return read(client, null).prefabs();
	}

	/** Whether files were added, changed or removed since {@code folder} was read. */
	public static boolean hasChanged(Minecraft client, Folder folder) {
		Map<Path, Stamp> stamps = new TreeMap<>();
		folder.entries().forEach((file, entry) -> stamps.put(file, entry.stamp()));
		return !stamps.equals(files(client));
	}

	/** @param previous an earlier result; files that are still the same aren't read again */
	public static Folder read(Minecraft client, @Nullable Folder previous) {
		Map<Path, Entry> entries = new LinkedHashMap<>();
		List<String> unreadable = new ArrayList<>();
		files(client).forEach((file, stamp) -> {
			Entry entry = previous == null ? null : previous.entries().get(file);
			if (entry == null || !entry.stamp().equals(stamp)) {
				entry = new Entry(stamp, tryRead(file));
			}
			if (entry.prefab() == null) {
				unreadable.add(file.getFileName().toString());
			} else {
				file = nameAfterPrefab(client, file, entry.prefab());
			}
			entries.put(file, entry);
		});
		List<Prefab> prefabs = tellApart(entries);
		prefabs.sort(Comparator.comparingLong(Prefab::modifiedAt).reversed());
		return new Folder(prefabs, unreadable, entries);
	}

	private static Map<Path, Stamp> files(Minecraft client) {
		Map<Path, Stamp> result = new TreeMap<>();
		Path dir = dir(client);
		if (!Files.isDirectory(dir)) {
			return result;
		}
		try {
			Files.walkFileTree(dir, Set.of(FileVisitOption.FOLLOW_LINKS), 1, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
					String name = file.getFileName().toString();
					if (!attributes.isDirectory() && !name.startsWith(".") && name.length() != stem(file).length()) {
						result.put(file, new Stamp(attributes.lastModifiedTime().toMillis(), attributes.size()));
					}
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult visitFileFailed(Path file, IOException e) {
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to list prefabs", e);
		}
		return result;
	}

	private static @Nullable Prefab tryRead(Path file) {
		try {
			return readFile(file);
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.error("Failed to read prefab {}", file, e);
			return null;
		}
	}

	/** The file may come from anyone, so whatever is wrong with it ends in an {@link IOException}. */
	private static Prefab readFile(Path file) throws IOException {
		try {
			// A small file can unpack to something enormous.
			NbtAccounter limit = NbtAccounter.create(Runtime.getRuntime().maxMemory());
			return Prefab.load(NbtIo.readCompressed(file, limit));
		} catch (RuntimeException | OutOfMemoryError | StackOverflowError e) {
			throw new IOException("Not a usable prefab: " + file.getFileName(), e);
		}
	}

	/** Gives a file that is still named by its id a name that tells what it is. */
	private static Path nameAfterPrefab(Minecraft client, Path file, Prefab prefab) {
		if (!ID.matcher(stem(file)).matches()) {
			return file;
		}
		try {
			return Files.move(file, unusedFile(dir(client), cleanName(prefab.name(), "")));
		} catch (IOException e) {
			SurvivalCreativityMod.LOGGER.warn("Failed to rename prefab {}", file, e);
			return file;
		}
	}

	/**
	 * Settles what each prefab is called, and gives every one a name and id of its own. Where
	 * two claim the same, the one whose file has that very name keeps it.
	 */
	private static List<Prefab> tellApart(Map<Path, Entry> entries) {
		List<Named> inOrder = new ArrayList<>();
		List<Named> renamed = new ArrayList<>();
		List<Named> copies = new ArrayList<>();
		entries.forEach((file, entry) -> {
			Prefab prefab = entry.prefab();
			if (prefab == null) {
				return;
			}
			String stem = Normalizer.normalize(stem(file), Normalizer.Form.NFC);
			String name = cleanName(prefab.name(), stem);
			if (Normalizer.normalize(fileName(name), Normalizer.Form.NFC).equalsIgnoreCase(stem)) {
				inOrder.add(new Named(file, prefab, name));
			} else if (ID.matcher(stem).matches() || isSameName(stem, name) || isNumberedCopy(stem, name)) {
				copies.add(new Named(file, prefab, name));
			} else {
				// Somebody renamed the file, so that is what they want it to be called.
				renamed.add(new Named(file, prefab, cleanName(stem, name)));
			}
		});
		inOrder.addAll(renamed);
		inOrder.addAll(copies);

		List<Prefab> result = new ArrayList<>();
		Set<String> names = new HashSet<>();
		Set<UUID> ids = new HashSet<>();
		for (Named named : inOrder) {
			Prefab prefab = named.prefab();
			String name = uniqueName(named.name(), names);
			names.add(nameKey(name));
			UUID id = prefab.id();
			if (!ids.add(id)) {
				// A copy, or someone's version of the same prefab. Always gets the same id this way.
				id = UUID.nameUUIDFromBytes((id + "/" + named.file().getFileName()).getBytes(StandardCharsets.UTF_8));
				ids.add(id);
			}
			result.add(prefab.storedAs(id, name, named.file()));
		}
		return result;
	}

	/** Regardless of what sending a file does to its name: {@code Little_House} is {@code Little House}. */
	private static boolean isSameName(String first, String second) {
		String key = NOT_LETTER_OR_DIGIT.matcher(nameKey(first)).replaceAll(" ").trim();
		return !key.isEmpty() && key.equals(NOT_LETTER_OR_DIGIT.matcher(nameKey(second)).replaceAll(" ").trim());
	}

	/** {@code House (1)} for {@code House}, or for {@code House 2} as it is called once that is taken. */
	private static boolean isNumberedCopy(String stem, String name) {
		String original = COPY_NUMBER.matcher(stem).replaceFirst("");
		return !original.equals(stem)
			&& (isSameName(original, name) || isSameName(original, UNIQUE_NUMBER.matcher(name).replaceFirst("")));
	}

	/** {@code name} as it could have been typed in, or {@code fallback} if nothing is left of it. */
	private static String cleanName(String name, String fallback) {
		String clean = StringUtil.filterText(name).trim();
		if (clean.length() > MAX_NAME_LENGTH) {
			clean = clean.substring(0, MAX_NAME_LENGTH).trim();
		}
		if (!clean.isEmpty()) {
			return clean;
		}
		return fallback.isEmpty() ? Prefab.UNTITLED : cleanName(fallback, "");
	}

	// —— Writing ——

	/** Into the file the prefab came from, or a new one named after it. */
	public static void save(Minecraft client, Prefab prefab) throws IOException {
		Path dir = dir(client);
		Files.createDirectories(dir);
		Path file = prefab.file() != null ? prefab.file() : unusedFile(dir, prefab.name());
		write(file, temp -> NbtIo.writeCompressed(prefab.save(), temp));
	}

	/**
	 * Copies a prefab file from elsewhere into the folder.
	 *
	 * @throws IOException also if it isn't a prefab
	 */
	public static void add(Minecraft client, Path source) throws IOException {
		readFile(source);
		Path dir = dir(client);
		Files.createDirectories(dir);
		Path sameName = dir.resolve(stem(source) + EXTENSION);
		if (Files.exists(sameName) && Files.mismatch(source, sameName) == -1L) {
			return;
		}
		write(unusedFile(dir, stem(source)), temp -> Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING));
	}

	/** Deletes the file the prefab came from. */
	public static void delete(Prefab prefab) throws IOException {
		if (prefab.file() != null) {
			Files.deleteIfExists(prefab.file());
		}
	}

	private interface Content {
		void writeTo(Path file) throws IOException;
	}

	/** Writes to a temp file first, so a crash mid-save never leaves a half-written prefab. */
	private static void write(Path file, Content content) throws IOException {
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		try {
			content.writeTo(temp);
			try {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	// —— File names ——

	private static String stem(Path file) {
		String name = file.getFileName().toString();
		int end = name.length() - EXTENSION.length();
		return end > 0 && name.regionMatches(true, end, EXTENSION, 0, EXTENSION.length()) ? name.substring(0, end) : name;
	}

	private static Path unusedFile(Path dir, String name) {
		String stem = fileName(name);
		try {
			dir.resolve(stem);
		} catch (InvalidPathException e) {
			// Some systems are set up for plain letters only.
			stem = stem.replaceAll("[^ -~]", "_");
		}
		Path file = dir.resolve(stem + EXTENSION);
		for (int i = 2; Files.exists(file); i++) {
			file = dir.resolve(stem + " (" + i + ")" + EXTENSION);
		}
		return file;
	}

	/** {@code name} without anything a file name can't have on one system or another. */
	private static String fileName(String name) {
		StringBuilder builder = new StringBuilder();
		name.trim().codePoints().forEach(c -> builder.appendCodePoint(
			Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE || FORBIDDEN_IN_FILE_NAMES.indexOf(c) >= 0
				? '_' : c));
		String result = builder.toString().replaceFirst("[. ]+$", "").replaceFirst("^\\.", "_");
		if (result.isEmpty()) {
			return "Prefab";
		}
		return FileUtil.isPathPartPortable(result) ? result : "_" + result;
	}

	// —— Names ——

	/** Case- and surrounding-space-insensitive key, so "House" and " house " count as the same name. */
	public static String nameKey(String name) {
		return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
	}

	/** Name keys of every saved prefab. */
	public static Set<String> takenNameKeys(Minecraft client) {
		Set<String> keys = new HashSet<>();
		loadAll(client).forEach(prefab -> keys.add(nameKey(prefab.name())));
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
