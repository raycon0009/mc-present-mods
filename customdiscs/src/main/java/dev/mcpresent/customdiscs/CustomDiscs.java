package dev.mcpresent.customdiscs;

import java.util.Comparator;
import java.util.List;

import dev.mcpresent.customdiscs.sync.PackInjector;
import dev.mcpresent.customdiscs.sync.SyncServer;
import dev.mcpresent.customdiscs.sync.SyncedContent;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.EitherHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomModelData;

public final class CustomDiscs implements ModInitializer {
	public static final String MOD_ID = "customdiscs";

	public static final ResourceKey<Item> DISC_KEY = ResourceKey.create(Registries.ITEM, id("custom_music_disc"));
	public static final Item DISC = new Item(new Item.Properties().setId(DISC_KEY).stacksTo(1).rarity(Rarity.RARE));

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.ITEM, DISC_KEY, DISC);

		CreativeModeTab tab = FabricItemGroup.builder()
				.title(Component.translatable("itemGroup." + MOD_ID))
				.icon(() -> new ItemStack(DISC))
				.displayItems((params, output) -> params.holders().lookup(Registries.JUKEBOX_SONG).ifPresent(songs ->
						songs.listElements()
								.filter(song -> song.key().identifier().getNamespace().equals(MOD_ID))
								.sorted(Comparator.comparing(song -> song.value().description().getString().toLowerCase(java.util.Locale.ROOT)))
								.forEach(song -> output.accept(discFor(song)))))
				.build();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("discs"), tab);

		// The data pack with one jukebox_song per file. Re-scanned whenever the
		// server (re)discovers its data packs, i.e. when a world loads.
		PackInjector.register(PackType.SERVER_DATA, MOD_ID + ":songs", "Custom Discs songs", () -> {
			SyncedContent content = MusicScanner.scan();
			SyncServer.setCurrent(content);
			return content.dataPackFiles();
		});
		SyncServer.init();
	}

	/** A disc that plays this song, with a label colour picked from the song's id. */
	public static ItemStack discFor(Holder<JukeboxSong> song) {
		ItemStack stack = new ItemStack(DISC);
		stack.set(DataComponents.JUKEBOX_PLAYABLE, new JukeboxPlayable(new EitherHolder<>(song)));
		String key = song.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		float hue = (key.hashCode() & 0xFFFF) / 65536f;
		int color = Mth.hsvToRgb(hue, 0.6f, 0.95f);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(), List.of(color)));
		return stack;
	}
}
