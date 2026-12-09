package dev.mcpresent.customdiscs.client.audio;

import java.io.IOException;
import java.io.InputStream;

import javax.sound.sampled.AudioFormat;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.DecoderException;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import net.minecraft.client.sounds.FloatSampleSource;

/** Streams an MP3 file as PCM using JLayer, one MP3 frame per chunk. */
public final class Mp3AudioStream implements FloatSampleSource {
	private static final int MAX_BAD_FRAMES = 32;

	private final InputStream input;
	private final Bitstream bitstream;
	private final Decoder decoder = new Decoder();
	private final AudioFormat format;
	private Header pending;

	public Mp3AudioStream(InputStream input) throws IOException {
		this.input = input;
		this.bitstream = new Bitstream(input);
		try {
			this.pending = bitstream.readFrame();
		} catch (BitstreamException e) {
			throw new IOException("Not a valid MP3 file", e);
		}
		if (pending == null) {
			throw new IOException("MP3 file has no audio frames");
		}
		int channels = pending.mode() == Header.SINGLE_CHANNEL ? 1 : 2;
		this.format = new AudioFormat(pending.frequency(), 16, channels, true, false);
	}

	@Override
	public AudioFormat getFormat() {
		return format;
	}

	@Override
	public boolean readChunk(FloatConsumer output) throws IOException {
		for (int attempt = 0; attempt < MAX_BAD_FRAMES; attempt++) {
			Header header;
			try {
				header = pending != null ? pending : bitstream.readFrame();
			} catch (BitstreamException e) {
				return false; // end of usable data
			}
			pending = null;
			if (header == null) {
				return false;
			}
			try {
				SampleBuffer buffer = (SampleBuffer) decoder.decodeFrame(header, bitstream);
				short[] samples = buffer.getBuffer();
				int length = buffer.getBufferLength();
				int channels = format.getChannels();
				int decodedChannels = buffer.getChannelCount();
				if (decodedChannels == channels) {
					for (int i = 0; i < length; i++) {
						output.accept(samples[i] / 32768f);
					}
				} else {
					// Channel layout changed mid-file; average to mono and duplicate if needed.
					for (int i = 0; i + decodedChannels - 1 < length; i += decodedChannels) {
						float sum = 0;
						for (int c = 0; c < decodedChannels; c++) {
							sum += samples[i + c];
						}
						float value = sum / decodedChannels / 32768f;
						for (int c = 0; c < channels; c++) {
							output.accept(value);
						}
					}
				}
				return true;
			} catch (DecoderException e) {
				// Skip a damaged frame and try the next one.
			} finally {
				bitstream.closeFrame();
			}
		}
		return false;
	}

	@Override
	public void close() throws IOException {
		try {
			bitstream.close();
		} catch (BitstreamException e) {
			input.close();
		}
	}
}
