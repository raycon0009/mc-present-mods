package dev.mcpresent.forcedskin;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.common.collect.ImmutableMultimap;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lets players pick a skin from a server-side library with /skin. Two files
 * in the config folder:
 *
 * <ul>
 * <li>forcedskin.json, edited by hand: the library of signed skins, by name.
 * <pre>
 * { "skins": { "suit": { "value": "...", "signature": "..." } } }
 * </pre>
 * value and signature come from uploading the skin PNG to mineskin.org; the
 * client ignores skins that aren't signed by Mojang, so both are required.</li>
 * <li>forcedskin_players.json, written by /skin: which skin each player chose.</li>
 * </ul>
 *
 * The chosen skin is put on the player's profile when they log in, so a
 * change shows up the next time they join. Both files are re-read on every
 * login, so neither needs a restart.
 */
public final class ForcedSkin implements ModInitializer {
	public static final String MOD_ID = "forcedskin";
	static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private static Path libraryFile() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json");
	}

	private static Path playersFile() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + "_players.json");
	}

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> SkinCommand.register(dispatcher));

		Path file = libraryFile();
		if (Files.exists(file)) return;
		JsonObject root = new JsonObject();
		root.addProperty("_help", "Add one entry per skin under \"skins\": a short name (no spaces), then the value and signature mineskin.org gives for the PNG. Players pick one with /skin set <name>.");
		root.add("skins", new JsonObject());
		write(file, root);
	}

	// ---- skin library ----

	/** Names of the skins in the library that have both a value and a signature. */
	static List<String> skinNames() {
		List<String> names = new ArrayList<>();
		JsonObject skins = section(read(libraryFile()), "skins");
		for (Map.Entry<String, JsonElement> e : skins.entrySet()) {
			if (e.getValue().isJsonObject() && isComplete(e.getValue().getAsJsonObject())) names.add(e.getKey());
		}
		names.sort(String.CASE_INSENSITIVE_ORDER);
		return names;
	}

	/** The library's spelling of a skin name, or null if there's no usable skin by that name. */
	static @Nullable String findSkinName(String name) {
		for (String n : skinNames()) {
			if (n.equalsIgnoreCase(name)) return n;
		}
		return null;
	}

	private static @Nullable JsonObject skin(String name) {
		JsonObject skins = section(read(libraryFile()), "skins");
		for (Map.Entry<String, JsonElement> e : skins.entrySet()) {
			if (e.getKey().equalsIgnoreCase(name) && e.getValue().isJsonObject()) return e.getValue().getAsJsonObject();
		}
		return null;
	}

	private static boolean isComplete(JsonObject skin) {
		return !string(skin, "value").isEmpty() && !string(skin, "signature").isEmpty();
	}

	// ---- player choices ----

	static synchronized @Nullable String chosenSkin(String player) {
		JsonElement e = section(read(playersFile()), "players").get(player.toLowerCase(Locale.ROOT));
		return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
	}

	/** Saves a player's choice; a null skin clears it. */
	static synchronized void setChosenSkin(String player, @Nullable String skin) {
		JsonObject root = read(playersFile());
		JsonObject players = section(root, "players");
		String key = player.toLowerCase(Locale.ROOT);
		if (skin == null) players.remove(key);
		else players.addProperty(key, skin);
		root.add("players", players);
		write(playersFile(), root);
	}

	// ---- login hook ----

	/** Returns the profile wearing the player's chosen skin, or unchanged if they haven't picked one. */
	public static GameProfile apply(GameProfile profile) {
		if (profile.name() == null) return profile;
		String choice = chosenSkin(profile.name());
		if (choice == null) return profile;

		JsonObject skin = skin(choice);
		if (skin == null || !isComplete(skin)) {
			LOGGER.warn("{} chose skin '{}', but it's missing from {} or has no value/signature", profile.name(), choice, libraryFile().getFileName());
			return profile;
		}

		ImmutableMultimap.Builder<String, Property> props = ImmutableMultimap.builder();
		profile.properties().entries().stream()
				.filter(e -> !e.getKey().equals("textures"))
				.forEach(e -> props.put(e.getKey(), e.getValue()));
		props.put("textures", new Property("textures", string(skin, "value"), string(skin, "signature")));

		LOGGER.info("Giving {} the '{}' skin", profile.name(), choice);
		return new GameProfile(profile.id(), profile.name(), new PropertyMap(props.build()));
	}

	// ---- json helpers ----

	private static JsonObject read(Path file) {
		if (!Files.exists(file)) return new JsonObject();
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			JsonElement root = JsonParser.parseReader(r);
			if (root.isJsonObject()) return root.getAsJsonObject();
		} catch (Exception e) {
			LOGGER.error("Couldn't read {}", file, e);
		}
		return new JsonObject();
	}

	private static void write(Path file, JsonObject root) {
		try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			GSON.toJson(root, w);
		} catch (IOException e) {
			LOGGER.error("Couldn't write {}", file, e);
		}
	}

	private static JsonObject section(JsonObject root, String key) {
		JsonElement e = root.get(key);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
	}

	private static String string(JsonObject obj, String key) {
		JsonElement e = obj.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsString().trim() : "";
	}
}
