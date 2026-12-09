package dev.mcpresent.sharedtemplate.sync;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Configuration-phase packets for sending the server's files to clients.
 *
 * <pre>
 * server -> client  Manifest(fingerprint, [path, sha1, size]...)
 * client -> server  Request(sha1, offset)        (a few in flight at a time)
 * server -> client  Chunk(sha1, offset, bytes)
 * client -> server  Done                          (after the resource reload)
 * </pre>
 */
public final class SyncPayloads {
	public static final String MOD_ID = "sharedtemplate";
	/** Bytes per chunk; well under the 1 MiB custom-payload limit. */
	public static final int CHUNK_SIZE = 512 * 1024;

	private SyncPayloads() {
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	public record Manifest(String fingerprint, List<SyncedContent.Entry> files) implements CustomPacketPayload {
		public static final Type<Manifest> TYPE = new Type<>(id("manifest"));
		public static final StreamCodec<FriendlyByteBuf, Manifest> CODEC = CustomPacketPayload.codec(Manifest::write, Manifest::read);

		private static Manifest read(FriendlyByteBuf buf) {
			String fingerprint = buf.readUtf();
			int count = buf.readVarInt();
			List<SyncedContent.Entry> files = new ArrayList<>(count);
			for (int i = 0; i < count; i++) {
				files.add(new SyncedContent.Entry(buf.readUtf(), buf.readUtf(), buf.readVarLong()));
			}
			return new Manifest(fingerprint, files);
		}

		private void write(FriendlyByteBuf buf) {
			buf.writeUtf(fingerprint);
			buf.writeVarInt(files.size());
			for (SyncedContent.Entry e : files) {
				buf.writeUtf(e.path());
				buf.writeUtf(e.hash());
				buf.writeVarLong(e.size());
			}
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record Request(String hash, long offset) implements CustomPacketPayload {
		public static final Type<Request> TYPE = new Type<>(id("request"));
		public static final StreamCodec<FriendlyByteBuf, Request> CODEC = CustomPacketPayload.codec(Request::write, Request::read);

		private static Request read(FriendlyByteBuf buf) {
			return new Request(buf.readUtf(64), buf.readVarLong());
		}

		private void write(FriendlyByteBuf buf) {
			buf.writeUtf(hash, 64);
			buf.writeVarLong(offset);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record Chunk(String hash, long offset, byte[] data) implements CustomPacketPayload {
		public static final Type<Chunk> TYPE = new Type<>(id("chunk"));
		public static final StreamCodec<FriendlyByteBuf, Chunk> CODEC = CustomPacketPayload.codec(Chunk::write, Chunk::read);

		private static Chunk read(FriendlyByteBuf buf) {
			return new Chunk(buf.readUtf(64), buf.readVarLong(), buf.readByteArray(CHUNK_SIZE));
		}

		private void write(FriendlyByteBuf buf) {
			buf.writeUtf(hash, 64);
			buf.writeVarLong(offset);
			buf.writeByteArray(data);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record Done() implements CustomPacketPayload {
		public static final Type<Done> TYPE = new Type<>(id("done"));
		public static final StreamCodec<FriendlyByteBuf, Done> CODEC = StreamCodec.unit(new Done());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
