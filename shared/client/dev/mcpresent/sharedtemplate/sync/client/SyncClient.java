package dev.mcpresent.sharedtemplate.sync.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.mcpresent.sharedtemplate.sync.Hashing;
import dev.mcpresent.sharedtemplate.sync.PackInjector;
import dev.mcpresent.sharedtemplate.sync.SyncPayloads;
import dev.mcpresent.sharedtemplate.sync.SyncServer;
import dev.mcpresent.sharedtemplate.sync.SyncedContent;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;

/**
 * Client side of the file sync. Downloads whatever the server lists that is
 * not already cached (by SHA-1), then puts the files in an always-on resource
 * pack and reloads resources if anything changed.
 */
public final class SyncClient {
	private static final Logger LOGGER = LoggerFactory.getLogger(SyncPayloads.MOD_ID + "/sync");
	private static final int WINDOW = 3;

	/** Files of the resource pack as currently loaded. */
	private static volatile Map<String, IoSupplier<InputStream>> activeFiles = Map.of();
	private static String activeFingerprint = "";

	private static Download download;

	private SyncClient() {
	}

	public static Path cacheDir() {
		return FabricLoader.getInstance().getGameDir().resolve(".mod_cache").resolve(SyncPayloads.MOD_ID);
	}

	public static void init(String packTitle) {
		PackInjector.register(PackType.CLIENT_RESOURCES, SyncPayloads.MOD_ID + ":server_files", packTitle, () -> activeFiles);

		ClientConfigurationNetworking.registerGlobalReceiver(SyncPayloads.Manifest.TYPE,
				(payload, context) -> context.client().execute(() -> onManifest(payload, context.responseSender())));
		ClientConfigurationNetworking.registerGlobalReceiver(SyncPayloads.Chunk.TYPE,
				(payload, context) -> context.client().execute(() -> onChunk(payload)));
	}

	/** Where a file with this hash can be read locally, or null if it must be downloaded. */
	private static IoSupplier<InputStream> findLocal(String hash) {
		// Singleplayer: the integrated server in this same JVM already has it.
		// (Tests set the property to exercise the real download path.)
		if (!Boolean.getBoolean(SyncPayloads.MOD_ID + ".forceDownload")) {
			IoSupplier<InputStream> local = SyncServer.current().opener(hash);
			if (local != null) {
				return local;
			}
		}
		Path cached = cacheDir().resolve(hash);
		return Files.isRegularFile(cached) ? IoSupplier.create(cached) : null;
	}

	private static void onManifest(SyncPayloads.Manifest manifest, PacketSender sender) {
		abortDownload();
		Map<String, IoSupplier<InputStream>> files = new HashMap<>();
		Deque<SyncedContent.Entry> missing = new ArrayDeque<>();
		for (SyncedContent.Entry entry : manifest.files()) {
			if (!Hashing.isValid(entry.hash())) {
				LOGGER.warn("Ignoring file {} with an invalid hash", entry.path());
				continue;
			}
			IoSupplier<InputStream> local = findLocal(entry.hash());
			if (local != null) {
				files.put(entry.path(), local);
			} else {
				missing.add(entry);
			}
		}
		if (missing.isEmpty()) {
			finish(manifest.fingerprint(), files, sender);
			return;
		}
		long total = missing.stream().mapToLong(SyncedContent.Entry::size).sum();
		LOGGER.info("Downloading {} file(s), {} KiB, from the server", missing.size(), total / 1024);
		download = new Download(manifest.fingerprint(), files, missing, sender);
		download.startNext();
	}

	private static void onChunk(SyncPayloads.Chunk chunk) {
		Download d = download;
		if (d == null) {
			return;
		}
		try {
			d.accept(chunk);
		} catch (IOException e) {
			LOGGER.error("Failed to save a file from the server", e);
			d.skipCurrent();
		}
	}

	private static void finish(String fingerprint, Map<String, IoSupplier<InputStream>> files, PacketSender sender) {
		download = null;
		if (fingerprint.equals(activeFingerprint)) {
			sender.sendPacket(new SyncPayloads.Done());
			return;
		}
		activeFiles = Map.copyOf(files);
		activeFingerprint = fingerprint;
		LOGGER.info("Reloading resources with {} server file(s)", files.size());
		Minecraft.getInstance().reloadResourcePacks().whenComplete((ignored, error) -> sender.sendPacket(new SyncPayloads.Done()));
	}

	private static void abortDownload() {
		if (download != null) {
			download.closeQuietly();
			download = null;
		}
	}

	/** Downloads the missing files one after another. */
	private static final class Download {
		private final String fingerprint;
		private final Map<String, IoSupplier<InputStream>> files;
		private final Deque<SyncedContent.Entry> queue;
		private final PacketSender sender;

		private SyncedContent.Entry current;
		private Path partFile;
		private OutputStream out;
		private MessageDigest digest;
		private long received;
		private long requested;

		Download(String fingerprint, Map<String, IoSupplier<InputStream>> files, Deque<SyncedContent.Entry> queue, PacketSender sender) {
			this.fingerprint = fingerprint;
			this.files = files;
			this.queue = queue;
			this.sender = sender;
		}

		void startNext() {
			closeQuietly();
			current = queue.poll();
			if (current == null) {
				finish(fingerprint, files, sender);
				return;
			}
			try {
				Files.createDirectories(cacheDir());
				partFile = cacheDir().resolve(current.hash() + ".part");
				out = Files.newOutputStream(partFile, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
				digest = Hashing.newDigest();
				received = 0;
				requested = 0;
				if (current.size() == 0) {
					complete();
					return;
				}
				for (int i = 0; i < WINDOW; i++) {
					requestMore();
				}
			} catch (IOException e) {
				LOGGER.error("Could not create cache file for {}", current.path(), e);
				startNext();
			}
		}

		private void requestMore() {
			if (requested < current.size()) {
				sender.sendPacket(new SyncPayloads.Request(current.hash(), requested));
				requested += SyncPayloads.CHUNK_SIZE;
			}
		}

		void accept(SyncPayloads.Chunk chunk) throws IOException {
			if (current == null || !chunk.hash().equals(current.hash()) || chunk.offset() != received) {
				return;
			}
			if (chunk.data().length == 0) {
				throw new IOException("Server sent an empty chunk for " + current.path());
			}
			out.write(chunk.data());
			digest.update(chunk.data());
			received += chunk.data().length;
			if (received >= current.size()) {
				complete();
			} else {
				requestMore();
			}
		}

		private void complete() throws IOException {
			out.close();
			out = null;
			String actual = HexFormat.of().formatHex(digest.digest());
			if (!actual.equals(current.hash())) {
				Files.deleteIfExists(partFile);
				throw new IOException("Checksum mismatch for " + current.path());
			}
			Path target = cacheDir().resolve(current.hash());
			Files.move(partFile, target, StandardCopyOption.REPLACE_EXISTING);
			files.put(current.path(), IoSupplier.create(target));
			startNext();
		}

		void skipCurrent() {
			startNext();
		}

		void closeQuietly() {
			if (out != null) {
				try {
					out.close();
				} catch (IOException ignored) {
				}
				out = null;
			}
			if (partFile != null) {
				try {
					Files.deleteIfExists(partFile);
				} catch (IOException ignored) {
				}
				partFile = null;
			}
		}
	}
}
