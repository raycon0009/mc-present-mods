package dev.mcpresent.customdiscs.client;

import dev.mcpresent.customdiscs.sync.client.SyncClient;
import net.fabricmc.api.ClientModInitializer;

public final class CustomDiscsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		SyncClient.init("Custom Discs (server songs)");
	}
}
