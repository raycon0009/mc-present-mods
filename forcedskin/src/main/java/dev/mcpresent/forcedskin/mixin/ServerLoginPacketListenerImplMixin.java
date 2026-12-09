package dev.mcpresent.forcedskin.mixin;

import com.mojang.authlib.GameProfile;

import dev.mcpresent.forcedskin.ForcedSkin;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Every login path (online, offline, singleplayer host) hands the player's
 * profile to startClientVerification. Swapping it here means the skin is part
 * of the profile from the start, so it's sent to everyone, the player included.
 */
@Mixin(ServerLoginPacketListenerImpl.class)
public abstract class ServerLoginPacketListenerImplMixin {
	@ModifyVariable(method = "startClientVerification", at = @At("HEAD"), argsOnly = true)
	private GameProfile forcedskin$applySkin(GameProfile profile) {
		return ForcedSkin.apply(profile);
	}
}
