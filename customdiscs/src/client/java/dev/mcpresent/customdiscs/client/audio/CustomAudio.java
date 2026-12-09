package dev.mcpresent.customdiscs.client.audio;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;

import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.FloatSampleSource;
import net.minecraft.client.sounds.JOrbisAudioStream;

/** Opens a song file as Ogg Vorbis or MP3 depending on its contents, always as mono. */
public final class CustomAudio {
	private CustomAudio() {
	}

	public static AudioStream open(InputStream raw) throws IOException {
		BufferedInputStream in = raw instanceof BufferedInputStream b ? b : new BufferedInputStream(raw, 1 << 16);
		in.mark(4);
		byte[] magic = in.readNBytes(4);
		in.reset();
		FloatSampleSource source = magic.length == 4 && magic[0] == 'O' && magic[1] == 'g' && magic[2] == 'g' && magic[3] == 'S'
				? new JOrbisAudioStream(in)
				: new Mp3AudioStream(in);
		// Minecraft only plays mono sounds positionally (quieter with distance),
		// which is what a jukebox needs, so mix stereo songs down to one channel.
		return source.getFormat().getChannels() == 1 ? source : new MonoDownmix(source);
	}
}
