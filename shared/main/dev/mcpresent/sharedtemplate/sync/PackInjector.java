package dev.mcpresent.sharedtemplate.sync;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;

/**
 * Adds always-on virtual packs to Minecraft's pack repositories. The mixin on
 * PackRepository calls {@link #sourcesFor} whenever a vanilla repository for
 * data packs (server) or resource packs (client) is created.
 */
public final class PackInjector {
	private static final List<RepositorySource> DATA = new CopyOnWriteArrayList<>();
	private static final List<RepositorySource> ASSETS = new CopyOnWriteArrayList<>();

	private PackInjector() {
	}

	private static List<RepositorySource> sourcesFor(PackType type) {
		return type == PackType.SERVER_DATA ? DATA : ASSETS;
	}

	/** A source that asks, at discovery time, every pack registered for this type. */
	public static RepositorySource delegate(PackType type) {
		return consumer -> {
			for (RepositorySource source : sourcesFor(type)) {
				source.loadPacks(consumer);
			}
		};
	}

	/**
	 * Registers a required pack.
	 *
	 * @param files called each time the pack is discovered/opened; returns its current files
	 */
	public static void register(PackType type, String id, String title, Supplier<Map<String, IoSupplier<InputStream>>> files) {
		PackLocationInfo location = new PackLocationInfo(id, Component.literal(title), PackSource.BUILT_IN, Optional.empty());
		Pack.Metadata metadata = new Pack.Metadata(Component.literal(title), PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of());
		PackSelectionConfig selection = new PackSelectionConfig(true, Pack.Position.TOP, false);
		RepositorySource source = consumer -> {
			Map<String, IoSupplier<InputStream>> snapshot = files.get();
			Pack.ResourcesSupplier resources = new Pack.ResourcesSupplier() {
				@Override
				public PackResources openPrimary(PackLocationInfo info) {
					return new VirtualPack(info, snapshot);
				}

				@Override
				public PackResources openFull(PackLocationInfo info, Pack.Metadata meta) {
					return new VirtualPack(info, snapshot);
				}
			};
			consumer.accept(new Pack(location, resources, metadata, selection));
		};
		sourcesFor(type).add(source);
	}
}
