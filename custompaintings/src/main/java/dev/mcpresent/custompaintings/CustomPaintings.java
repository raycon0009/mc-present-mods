package dev.mcpresent.custompaintings;

import java.util.Comparator;
import java.util.Locale;

import dev.mcpresent.custompaintings.sync.PackInjector;
import dev.mcpresent.custompaintings.sync.SyncServer;
import dev.mcpresent.custompaintings.sync.SyncedContent;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class CustomPaintings implements ModInitializer {
	public static final String MOD_ID = "custompaintings";

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		CreativeModeTab tab = FabricItemGroup.builder()
				.title(Component.translatable("itemGroup." + MOD_ID))
				.icon(() -> new ItemStack(Items.PAINTING))
				.displayItems((params, output) -> params.holders().lookup(Registries.PAINTING_VARIANT).ifPresent(variants ->
						variants.listElements()
								.filter(v -> v.key().identifier().getNamespace().equals(MOD_ID))
								.sorted(Comparator.comparing(v -> v.value().title().map(Component::getString).orElse("").toLowerCase(Locale.ROOT)))
								.forEach(v -> {
									ItemStack stack = new ItemStack(Items.PAINTING);
									stack.set(DataComponents.PAINTING_VARIANT, v);
									output.accept(stack);
								})))
				.build();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("paintings"), tab);

		// The data pack with one painting_variant per image. Re-scanned whenever
		// the server (re)discovers its data packs, i.e. when a world loads.
		PackInjector.register(PackType.SERVER_DATA, MOD_ID + ":paintings", "Custom Paintings", () -> {
			SyncedContent content = PaintingScanner.scan();
			SyncServer.setCurrent(content);
			return content.dataPackFiles();
		});
		SyncServer.init();
	}
}
