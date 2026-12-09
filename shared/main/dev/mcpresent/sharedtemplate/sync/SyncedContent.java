package dev.mcpresent.sharedtemplate.sync;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.server.packs.resources.IoSupplier;

/**
 * One scan of the server's folder: the data-pack files that define registry
 * entries (songs / painting variants) and the asset files every client needs
 * (sound files, textures, sounds.json).
 *
 * <p>Client files are addressed by SHA-1, so a client can reuse anything it
 * has downloaded before, from any server.
 */
public final class SyncedContent {
	public static final SyncedContent EMPTY = new SyncedContent(Map.of(), List.of(), Map.of());

	/** A file a client must have, stored in its pack at {@code path}. */
	public record Entry(String path, String hash, long size) {
	}

	private final Map<String, byte[]> dataFiles;
	private final List<Entry> clientFiles;
	private final Map<String, IoSupplier<InputStream>> openers;
	private final String fingerprint;

	public SyncedContent(Map<String, byte[]> dataFiles, List<Entry> clientFiles, Map<String, IoSupplier<InputStream>> openersByHash) {
		this.dataFiles = Map.copyOf(dataFiles);
		List<Entry> sorted = new ArrayList<>(clientFiles);
		sorted.sort(Comparator.comparing(Entry::path));
		this.clientFiles = List.copyOf(sorted);
		this.openers = Map.copyOf(openersByHash);
		StringBuilder sb = new StringBuilder();
		for (Entry e : this.clientFiles) {
			sb.append(e.path()).append('=').append(e.hash()).append('\n');
		}
		this.fingerprint = Hashing.sha1(sb.toString().getBytes(StandardCharsets.UTF_8));
	}

	/** Files for the server-side data pack, keyed by path inside the pack ("data/..."). */
	public Map<String, IoSupplier<InputStream>> dataPackFiles() {
		Map<String, IoSupplier<InputStream>> map = new LinkedHashMap<>();
		dataFiles.forEach((path, bytes) -> map.put(path, () -> new java.io.ByteArrayInputStream(bytes)));
		return map;
	}

	public List<Entry> clientFiles() {
		return clientFiles;
	}

	public String fingerprint() {
		return fingerprint;
	}

	public IoSupplier<InputStream> opener(String hash) {
		return openers.get(hash);
	}

	/** Builder used by the mod-specific scanners. */
	public static final class Builder {
		private final Map<String, byte[]> dataFiles = new HashMap<>();
		private final List<Entry> clientFiles = new ArrayList<>();
		private final Map<String, IoSupplier<InputStream>> openers = new HashMap<>();

		public Builder data(String path, String json) {
			dataFiles.put(path, json.getBytes(StandardCharsets.UTF_8));
			return this;
		}

		public Builder clientFile(String path, String hash, long size, IoSupplier<InputStream> opener) {
			clientFiles.add(new Entry(path, hash, size));
			openers.put(hash, opener);
			return this;
		}

		public Builder clientBytes(String path, byte[] bytes) {
			String hash = Hashing.sha1(bytes);
			return clientFile(path, hash, bytes.length, () -> new java.io.ByteArrayInputStream(bytes));
		}

		public SyncedContent build() {
			return new SyncedContent(dataFiles, clientFiles, openers);
		}
	}
}
