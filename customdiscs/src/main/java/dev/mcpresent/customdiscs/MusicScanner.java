package dev.mcpresent.customdiscs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.mcpresent.customdiscs.sync.FileNames;
import dev.mcpresent.customdiscs.sync.Hashing;
import dev.mcpresent.customdiscs.sync.SyncedContent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.packs.resources.IoSupplier;

/**
 * Scans {@code <game dir>/custom_music} and turns every MP3/OGG into a jukebox
 * song (data pack) plus a streamed sound (resource pack for clients).
 */
public final class MusicScanner {
	private static final Logger LOGGER = LoggerFactory.getLogger(CustomDiscs.MOD_ID);
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final Set<String> EXTENSIONS = Set.of("mp3", "ogg");

	private record Analysed(long size, long modified, String hash, float seconds) {
	}

	/** Hashing and measuring a song reads the whole file, so remember results for unchanged files. */
	private static final Map<Path, Analysed> CACHE = new HashMap<>();

	private MusicScanner() {
	}

	public static Path folder() {
		return FabricLoader.getInstance().getGameDir().resolve("custom_music");
	}

	public static synchronized SyncedContent scan() {
		SyncedContent.Builder content = new SyncedContent.Builder();
		JsonObject soundsJson = new JsonObject();
		Set<String> usedIds = new HashSet<>();
		List<Path> files;
		try {
			files = FileNames.list(folder(), EXTENSIONS);
		} catch (IOException e) {
			LOGGER.error("Could not read {}", folder(), e);
			return SyncedContent.EMPTY;
		}

		int index = 0;
		for (Path file : files) {
			String extension = FileNames.extension(file);
			Analysed info;
			try {
				info = analyse(file, extension);
			} catch (IOException e) {
				LOGGER.warn("Skipping {}: {}", file.getFileName(), e.getMessage());
				continue;
			}
			String base = FileNames.baseName(file);
			String id = FileNames.uniqueId(base, usedIds);
			String title = FileNames.title(base);

			JsonObject song = new JsonObject();
			JsonObject soundEvent = new JsonObject();
			soundEvent.addProperty("sound_id", CustomDiscs.MOD_ID + ":song." + id);
			song.add("sound_event", soundEvent);
			JsonObject description = new JsonObject();
			description.addProperty("text", title);
			song.add("description", description);
			song.addProperty("length_in_seconds", Math.max(0.05f, info.seconds()));
			song.addProperty("comparator_output", 1 + index % 15);
			content.data("data/" + CustomDiscs.MOD_ID + "/jukebox_song/" + id + ".json", GSON.toJson(song));

			// Always stored under .ogg: Minecraft looks sounds up by that name.
			// The client checks the real format when it opens the file.
			content.clientFile("assets/" + CustomDiscs.MOD_ID + "/sounds/song/" + id + ".ogg",
					info.hash(), info.size(), IoSupplier.create(file));

			JsonObject sound = new JsonObject();
			sound.addProperty("name", CustomDiscs.MOD_ID + ":song/" + id);
			sound.addProperty("stream", true);
			JsonArray sounds = new JsonArray();
			sounds.add(sound);
			JsonObject event = new JsonObject();
			event.add("sounds", sounds);
			soundsJson.add("song." + id, event);
			index++;
		}

		content.clientBytes("assets/" + CustomDiscs.MOD_ID + "/sounds.json",
				GSON.toJson(soundsJson).getBytes(java.nio.charset.StandardCharsets.UTF_8));
		LOGGER.info("Loaded {} song(s) from {}", index, folder());
		return content.build();
	}

	private static Analysed analyse(Path file, String extension) throws IOException {
		long size = Files.size(file);
		long modified = Files.getLastModifiedTime(file).toMillis();
		Analysed cached = CACHE.get(file);
		if (cached != null && cached.size() == size && cached.modified() == modified) {
			return cached;
		}
		float seconds = AudioInfo.durationSeconds(file, extension);
		Analysed result = new Analysed(size, modified, Hashing.sha1(file), seconds);
		CACHE.put(file, result);
		return result;
	}
}
