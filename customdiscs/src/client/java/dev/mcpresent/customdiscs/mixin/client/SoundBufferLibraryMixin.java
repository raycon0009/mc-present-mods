package dev.mcpresent.customdiscs.mixin.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.mcpresent.customdiscs.CustomDiscs;
import dev.mcpresent.customdiscs.client.audio.CustomAudio;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.LoopingAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.Util;

/** Lets this mod's songs be MP3 as well as Ogg Vorbis, and makes them mono. */
@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {
	@Shadow
	@Final
	private ResourceProvider resourceManager;

	@Inject(method = "getStream", at = @At("HEAD"), cancellable = true)
	private void customdiscs$openSong(Identifier id, boolean looping, CallbackInfoReturnable<CompletableFuture<AudioStream>> cir) {
		if (!id.getNamespace().equals(CustomDiscs.MOD_ID)) {
			return;
		}
		cir.setReturnValue(CompletableFuture.supplyAsync(() -> {
			try {
				InputStream in = this.resourceManager.open(id);
				return looping ? new LoopingAudioStream(CustomAudio::open, in) : CustomAudio.open(in);
			} catch (IOException e) {
				throw new CompletionException(e);
			}
		}, Util.nonCriticalIoPool()));
	}
}
