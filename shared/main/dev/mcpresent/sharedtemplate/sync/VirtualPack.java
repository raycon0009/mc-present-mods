package dev.mcpresent.sharedtemplate.sync;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.IoSupplier;

/** A resource/data pack whose files live in memory (or anywhere an IoSupplier can reach). */
public final class VirtualPack implements PackResources {
	private final PackLocationInfo location;
	private final Map<String, IoSupplier<InputStream>> files;

	/** @param files path inside the pack ("assets/ns/..." or "data/ns/...") to contents */
	public VirtualPack(PackLocationInfo location, Map<String, IoSupplier<InputStream>> files) {
		this.location = location;
		this.files = Map.copyOf(files);
	}

	@Override
	public @Nullable IoSupplier<InputStream> getRootResource(String... path) {
		return null;
	}

	@Override
	public @Nullable IoSupplier<InputStream> getResource(PackType type, Identifier id) {
		return files.get(type.getDirectory() + "/" + id.getNamespace() + "/" + id.getPath());
	}

	@Override
	public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
		String prefix = type.getDirectory() + "/" + namespace + "/";
		String dirPrefix = prefix + path + "/";
		for (Map.Entry<String, IoSupplier<InputStream>> e : files.entrySet()) {
			String key = e.getKey();
			if (key.startsWith(dirPrefix)) {
				String idPath = key.substring(prefix.length());
				if (Identifier.isValidPath(idPath)) {
					output.accept(Identifier.fromNamespaceAndPath(namespace, idPath), e.getValue());
				}
			}
		}
	}

	@Override
	public Set<String> getNamespaces(PackType type) {
		Set<String> namespaces = new HashSet<>();
		String prefix = type.getDirectory() + "/";
		for (String key : files.keySet()) {
			if (key.startsWith(prefix)) {
				int slash = key.indexOf('/', prefix.length());
				if (slash > 0) {
					namespaces.add(key.substring(prefix.length(), slash));
				}
			}
		}
		return namespaces;
	}

	@Override
	public <T> @Nullable T getMetadataSection(MetadataSectionType<T> type) {
		return null;
	}

	@Override
	public PackLocationInfo location() {
		return location;
	}

	@Override
	public void close() {
	}
}
