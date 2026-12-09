package dev.mcpresent.customdiscs.test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import dev.mcpresent.customdiscs.CustomDiscs;
import dev.mcpresent.customdiscs.client.audio.CustomAudio;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

/**
 * End-to-end test of both mods: singleplayer first (files read locally), then
 * a real dedicated server with the client forced to download everything.
 */
public class ModsClientGameTest implements FabricClientGameTest {
	private static final List<String> MEDIA = List.of(
			"custom_music/Test Song - Stereo.mp3",
			"custom_music/ogg_song.ogg",
			"custom_paintings/wide_landscape.jpg",
			"custom_paintings/tall portrait.png",
			"custom_paintings/banner_3x1.png",
			"custom_paintings/square.png");

	/** id -> expected seconds (MP3 encoders pad a few ms). */
	private static final Map<String, Float> SONGS = Map.of("test_song_stereo", 8f, "ogg_song", 6f);
	/** id -> {width, height} in blocks. */
	private static final Map<String, int[]> PAINTINGS = Map.of(
			"wide_landscape", new int[] {4, 2},
			"tall_portrait", new int[] {2, 4},
			"banner", new int[] {3, 1},
			"square", new int[] {2, 2});

	@Override
	public void runTest(ClientGameTestContext context) {
		Path gameDir = FabricLoader.getInstance().getGameDir();
		installMedia(gameDir);
		deleteRecursively(gameDir.resolve(".mod_cache"));

		log("=== singleplayer ===");
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getClientWorld().waitForChunksRender();
			checkClient(context, "singleplayer");
			showcase(context, singleplayer.getServer(), "singleplayer");
		}

		log("=== dedicated server, forced download ===");
		System.setProperty("customdiscs.forceDownload", "true");
		System.setProperty("custompaintings.forceDownload", "true");
		try (TestDedicatedServerContext server = context.worldBuilder().createServer();
				TestServerConnection connection = server.connect()) {
			connection.getClientWorld().waitForChunksRender();
			for (String mod : List.of("customdiscs", "custompaintings")) {
				Path cache = gameDir.resolve(".mod_cache").resolve(mod);
				long files = count(cache);
				log(mod + " downloaded " + files + " file(s) into " + cache);
				check(files > 0, mod + " downloaded nothing");
			}
			checkClient(context, "server");
			showcase(context, server, "server");
		}
		log("=== ALL CHECKS PASSED ===");
	}

	private static void checkClient(ClientGameTestContext context, String phase) {
		context.runOnClient(mc -> {
			var access = mc.level.registryAccess();
			Registry<JukeboxSong> songs = access.lookupOrThrow(Registries.JUKEBOX_SONG);
			SONGS.forEach((id, seconds) -> {
				JukeboxSong song = songs.getValue(Identifier.fromNamespaceAndPath("customdiscs", id));
				check(song != null, phase + ": song " + id + " missing");
				log(phase + ": song " + id + " = '" + song.description().getString() + "', " + song.lengthInSeconds() + " s");
				check(Math.abs(song.lengthInSeconds() - seconds) < 0.3f, phase + ": wrong length for " + id);
			});
			Registry<PaintingVariant> paintings = access.lookupOrThrow(Registries.PAINTING_VARIANT);
			PAINTINGS.forEach((id, size) -> {
				PaintingVariant variant = paintings.getValue(Identifier.fromNamespaceAndPath("custompaintings", id));
				check(variant != null, phase + ": painting " + id + " missing");
				log(phase + ": painting " + id + " = " + variant.width() + "x" + variant.height());
				check(variant.width() == size[0] && variant.height() == size[1], phase + ": wrong size for " + id);
			});

			CreativeModeTabs.tryRebuildTabContents(mc.player.connection.enabledFeatures(), true, access);
			for (String tabId : List.of("customdiscs:discs", "custompaintings:paintings")) {
				CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.parse(tabId));
				int items = tab.getDisplayItems().size();
				log(phase + ": creative tab " + tabId + " has " + items + " item(s)");
				check(items == (tabId.startsWith("customdiscs") ? SONGS.size() : PAINTINGS.size()), phase + ": wrong tab size");
			}
		});

		// Decode each song through the same path the sound engine uses.
		var resources = context.computeOnClient(Minecraft::getResourceManager);
		for (Map.Entry<String, Float> song : SONGS.entrySet()) {
			Identifier file = Identifier.fromNamespaceAndPath("customdiscs", "sounds/song/" + song.getKey() + ".ogg");
			try (InputStream in = resources.open(file); AudioStream stream = CustomAudio.open(in)) {
				long bytes = 0;
				ByteBuffer buffer;
				while ((buffer = stream.read(65536)).hasRemaining()) {
					bytes += buffer.remaining();
				}
				float seconds = bytes / 2f / stream.getFormat().getSampleRate();
				log(phase + ": decoded " + song.getKey() + ": " + stream.getFormat() + ", " + seconds + " s");
				check(stream.getFormat().getChannels() == 1, "song not mono");
				check(Math.abs(seconds - song.getValue()) < 0.3f, "decoded length off for " + song.getKey());
			} catch (IOException e) {
				throw new UncheckedIOException(phase + ": could not decode " + file, e);
			}
		}

		// Textures made it into the painting atlas (not the missing-texture sprite).
		context.runOnClient(mc -> {
			for (String id : PAINTINGS.keySet()) {
				check(mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath("custompaintings", "textures/painting/" + id + ".png")).isPresent(),
						phase + ": texture for " + id + " missing");
			}
		});
	}

	/** Hangs the paintings on a wall, plays a disc and takes a screenshot. */
	private static void showcase(ClientGameTestContext context, TestServerContext server, String phase) {
		server.runCommand("gamemode creative @a");
		server.runCommand("fill -8 -61 -6 8 -53 -5 minecraft:white_concrete");
		server.runCommand("fill -8 -60 -4 8 -50 4 minecraft:air");
		server.runCommand("tp @a 0 -60 3 180 0");
		server.runCommand("time set noon");
		server.runOnServer(mc -> {
			ServerLevel level = mc.overworld();
			hang(level, "wide_landscape", new BlockPos(-5, -59, -4));
			hang(level, "tall_portrait", new BlockPos(0, -59, -4));
			hang(level, "banner", new BlockPos(5, -56, -4));
			BlockPos jukebox = new BlockPos(0, -60, 1);
			level.setBlockAndUpdate(jukebox, net.minecraft.world.level.block.Blocks.JUKEBOX.defaultBlockState());
			Holder<JukeboxSong> song = level.registryAccess().lookupOrThrow(Registries.JUKEBOX_SONG)
					.getOrThrow(ResourceKey.create(Registries.JUKEBOX_SONG, Identifier.fromNamespaceAndPath("customdiscs", "test_song_stereo")));
			((JukeboxBlockEntity) level.getBlockEntity(jukebox)).setTheItem(CustomDiscs.discFor(song));
		});
		context.waitTicks(30);
		context.runOnClient(mc -> check(mc.getSoundManager().getSoundEvent(Identifier.fromNamespaceAndPath("customdiscs", "song.test_song_stereo")) != null,
				"sound event not registered on client"));
		context.takeScreenshot("mods-" + phase);
	}

	private static void hang(ServerLevel level, String id, BlockPos pos) {
		Holder<PaintingVariant> variant = level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT)
				.getOrThrow(ResourceKey.create(Registries.PAINTING_VARIANT, Identifier.fromNamespaceAndPath("custompaintings", id)));
		Painting painting = new Painting(level, pos, Direction.SOUTH, variant);
		check(painting.survives(), "painting " + id + " does not fit at " + pos);
		level.addFreshEntity(painting);
	}

	private static void installMedia(Path gameDir) {
		for (String name : MEDIA) {
			try (InputStream in = ModsClientGameTest.class.getResourceAsStream("/testmedia/" + name)) {
				check(in != null, "test file missing: " + name);
				Path target = gameDir.resolve(name);
				Files.createDirectories(target.getParent());
				Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
	}

	private static long count(Path dir) {
		if (!Files.isDirectory(dir)) {
			return 0;
		}
		try (Stream<Path> files = Files.list(dir)) {
			return files.filter(p -> !p.toString().endsWith(".part")).count();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void deleteRecursively(Path dir) {
		if (!Files.exists(dir)) {
			return;
		}
		try (Stream<Path> paths = Files.walk(dir)) {
			paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static void log(String message) {
		System.out.println("[mods-test] " + message);
	}
}
