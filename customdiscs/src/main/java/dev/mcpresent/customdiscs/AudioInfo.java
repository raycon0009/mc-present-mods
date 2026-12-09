package dev.mcpresent.customdiscs;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.Header;

/** Reads the play length of MP3 and Ogg Vorbis files without decoding the audio. */
public final class AudioInfo {
	private AudioInfo() {
	}

	public static float durationSeconds(Path file, String extension) throws IOException {
		return switch (extension) {
			case "mp3" -> mp3Seconds(file);
			case "ogg" -> oggSeconds(file);
			default -> throw new IOException("Unsupported audio type: " + extension);
		};
	}

	private static float mp3Seconds(Path file) throws IOException {
		try (InputStream in = new BufferedInputStream(Files.newInputStream(file), 1 << 16)) {
			Bitstream bitstream = new Bitstream(in);
			double ms = 0;
			int frames = 0;
			try {
				Header header;
				while ((header = bitstream.readFrame()) != null) {
					ms += header.ms_per_frame();
					frames++;
					bitstream.closeFrame();
				}
			} catch (BitstreamException e) {
				if (frames == 0) {
					throw new IOException("Not a valid MP3 file", e);
				}
				// Trailing garbage after the last frame; keep what we have.
			}
			if (frames == 0) {
				throw new IOException("No MP3 frames found");
			}
			return (float) (ms / 1000.0);
		}
	}

	/** Length = last page's granule position (sample count) / sample rate from the identification header. */
	private static float oggSeconds(Path file) throws IOException {
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 16))) {
			long lastGranule = -1;
			int sampleRate = 0;
			byte[] header = new byte[27];
			while (true) {
				try {
					in.readFully(header);
				} catch (EOFException e) {
					break;
				}
				if (header[0] != 'O' || header[1] != 'g' || header[2] != 'g' || header[3] != 'S') {
					throw new IOException("Not a valid Ogg file");
				}
				long granule = 0;
				for (int i = 13; i >= 6; i--) {
					granule = (granule << 8) | (header[i] & 0xFF);
				}
				int segments = header[26] & 0xFF;
				byte[] table = new byte[segments];
				in.readFully(table);
				int bodySize = 0;
				for (byte b : table) {
					bodySize += b & 0xFF;
				}
				byte[] body = new byte[bodySize];
				in.readFully(body);
				if (sampleRate == 0 && bodySize >= 16 && body[0] == 1 && body[1] == 'v' && body[2] == 'o') {
					// packet type 1, "vorbis", version(4), channels(1), rate(4, little endian)
					sampleRate = (body[12] & 0xFF) | (body[13] & 0xFF) << 8 | (body[14] & 0xFF) << 16 | (body[15] & 0xFF) << 24;
				}
				if (granule > 0) {
					lastGranule = granule;
				}
			}
			if (sampleRate <= 0 || lastGranule <= 0) {
				throw new IOException("Could not read Ogg Vorbis length");
			}
			return (float) lastGranule / sampleRate;
		}
	}
}
