package dev.mcpresent.custompaintings.client;

import dev.mcpresent.custompaintings.sync.client.SyncClient;
import net.fabricmc.api.ClientModInitializer;

public final class CustomPaintingsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		SyncClient.init("Custom Paintings (server images)");
	}
}
