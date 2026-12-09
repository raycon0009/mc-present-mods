package dev.mcpresent.sharedtemplate.sync;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/** Helpers for turning a folder of user files into registry ids and titles. */
public final class FileNames {
	private FileNames() {
	}

	/** All files under {@code dir} with one of the extensions, skipping hidden files and folders. Sorted by path. */
	public static List<Path> list(Path dir, Set<String> extensions) throws IOException {
		Files.createDirectories(dir);
		List<Path> result = new ArrayList<>();
		try (Stream<Path> stream = Files.walk(dir)) {
			stream.filter(Files::isRegularFile)
					.filter(p -> !isHidden(dir, p))
					.filter(p -> extensions.contains(extension(p)))
					.sorted()
					.forEach(result::add);
		}
		return result;
	}

	private static boolean isHidden(Path root, Path file) {
		for (Path part : root.relativize(file)) {
			if (part.toString().startsWith(".")) {
				return true;
			}
		}
		return false;
	}

	public static String extension(Path file) {
		String name = file.getFileName().toString();
		int dot = name.lastIndexOf('.');
		return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
	}

	public static String baseName(Path file) {
		String name = file.getFileName().toString();
		int dot = name.lastIndexOf('.');
		return dot <= 0 ? name : name.substring(0, dot);
	}

	/** A registry-safe id ([a-z0-9_]) for this name, unique within {@code used}. */
	public static String uniqueId(String name, Set<String> used) {
		String id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
		if (id.isEmpty()) {
			id = "file";
		}
		String candidate = id;
		for (int i = 2; !used.add(candidate); i++) {
			candidate = id + "_" + i;
		}
		return candidate;
	}

	/** A human-readable title from a file name: underscores become spaces. */
	public static String title(String baseName) {
		String title = baseName.replace('_', ' ').trim().replaceAll("\\s+", " ");
		return title.isEmpty() ? baseName : title;
	}
}
