package dev.mcpresent.sharedtemplate.sync;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.packs.resources.IoSupplier;

/**
 * Server side of the file sync: while a player is in the configuration phase,
 * it sends them the manifest and serves the chunks they ask for. The player
 * only enters the world once their client says it is done.
 */
public final class SyncServer {
	private static final Logger LOGGER = LoggerFactory.getLogger(SyncPayloads.MOD_ID + "/sync");
	private static volatile SyncedContent current = SyncedContent.EMPTY;

	private SyncServer() {
	}

	/** The content from the latest scan of the server's folder. */
	public static SyncedContent current() {
		return current;
	}

	public static void setCurrent(SyncedContent content) {
		current = content;
	}

	public static void init() {
		PayloadTypeRegistry.configurationS2C().register(SyncPayloads.Manifest.TYPE, SyncPayloads.Manifest.CODEC);
		PayloadTypeRegistry.configurationS2C().register(SyncPayloads.Chunk.TYPE, SyncPayloads.Chunk.CODEC);
		PayloadTypeRegistry.configurationC2S().register(SyncPayloads.Request.TYPE, SyncPayloads.Request.CODEC);
		PayloadTypeRegistry.configurationC2S().register(SyncPayloads.Done.TYPE, SyncPayloads.Done.CODEC);

		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
			if (ServerConfigurationNetworking.canSend(handler, SyncPayloads.Manifest.TYPE)) {
				handler.addTask(new SyncTask(current));
			} else {
				LOGGER.warn("A client without the {} mod joined; it will not get the custom files", SyncPayloads.MOD_ID);
			}
		});

		ServerConfigurationNetworking.registerGlobalReceiver(SyncPayloads.Request.TYPE, (payload, context) -> {
			SyncedContent content = current;
			IoSupplier<InputStream> opener = content.opener(payload.hash());
			if (opener == null || payload.offset() < 0) {
				LOGGER.warn("Client asked for an unknown file {}", payload.hash());
				return;
			}
			try (InputStream in = opener.get()) {
				in.skipNBytes(payload.offset());
				byte[] data = in.readNBytes(SyncPayloads.CHUNK_SIZE);
				context.responseSender().sendPacket(new SyncPayloads.Chunk(payload.hash(), payload.offset(), data));
			} catch (IOException e) {
				LOGGER.error("Could not read file {} for a client", payload.hash(), e);
			}
		});

		ServerConfigurationNetworking.registerGlobalReceiver(SyncPayloads.Done.TYPE, (payload, context) ->
				context.server().execute(() -> context.networkHandler().completeTask(SyncTask.TYPE)));
	}

	private record SyncTask(SyncedContent content) implements ConfigurationTask {
		static final Type TYPE = new Type(SyncPayloads.MOD_ID + ":file_sync");

		@Override
		public void start(Consumer<Packet<?>> sender) {
			sender.accept(ServerConfigurationNetworking.createS2CPacket(
					new SyncPayloads.Manifest(content.fingerprint(), content.clientFiles())));
		}

		@Override
		public Type type() {
			return TYPE;
		}
	}
}
