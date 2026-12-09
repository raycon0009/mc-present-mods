package dev.mcpresent.customdiscs.client.audio;

import java.io.IOException;

import javax.sound.sampled.AudioFormat;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.minecraft.client.sounds.FloatSampleSource;

/** Averages all channels of a source into one. */
public final class MonoDownmix implements FloatSampleSource {
	private final FloatSampleSource source;
	private final int channels;
	private final AudioFormat format;

	public MonoDownmix(FloatSampleSource source) {
		this.source = source;
		AudioFormat in = source.getFormat();
		this.channels = in.getChannels();
		this.format = new AudioFormat(in.getSampleRate(), 16, 1, true, false);
	}

	@Override
	public AudioFormat getFormat() {
		return format;
	}

	@Override
	public boolean readChunk(FloatConsumer output) throws IOException {
		float[] sum = {0f};
		int[] count = {0};
		return source.readChunk(sample -> {
			sum[0] += sample;
			if (++count[0] == channels) {
				output.accept(sum[0] / channels);
				sum[0] = 0f;
				count[0] = 0;
			}
		});
	}

	@Override
	public void close() throws IOException {
		source.close();
	}
}
