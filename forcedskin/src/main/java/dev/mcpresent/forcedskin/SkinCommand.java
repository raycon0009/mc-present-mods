package dev.mcpresent.forcedskin;

import java.util.List;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /skin list                     everyone: the skins in the library
 * /skin set &lt;skin&gt;             everyone: pick a skin for yourself
 * /skin clear                    everyone: go back to no skin
 * /skin set &lt;skin&gt; &lt;player&gt;    ops: pick a skin for someone else
 * /skin clear &lt;player&gt;           ops: clear someone else's skin
 *
 * The choice is saved and applied the next time that player joins.
 */
final class SkinCommand {
	private static final SuggestionProvider<CommandSourceStack> SKIN_NAMES =
			(ctx, builder) -> SharedSuggestionProvider.suggest(ForcedSkin.skinNames(), builder);

	private SkinCommand() {}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("skin")
				.then(Commands.literal("list").executes(SkinCommand::list))
				.then(Commands.literal("set")
						.then(Commands.argument("skin", StringArgumentType.word())
								.suggests(SKIN_NAMES)
								.executes(ctx -> set(ctx, ctx.getSource().getPlayerOrException()))
								.then(Commands.argument("player", EntityArgument.player())
										.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
										.executes(ctx -> set(ctx, EntityArgument.getPlayer(ctx, "player"))))))
				.then(Commands.literal("clear")
						.executes(ctx -> clear(ctx, ctx.getSource().getPlayerOrException()))
						.then(Commands.argument("player", EntityArgument.player())
								.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
								.executes(ctx -> clear(ctx, EntityArgument.getPlayer(ctx, "player"))))));
	}

	private static int list(CommandContext<CommandSourceStack> ctx) {
		List<String> names = ForcedSkin.skinNames();
		if (names.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No skins yet. Add signed skins to config/forcedskin.json on the server."));
			return 0;
		}
		ctx.getSource().sendSuccess(() -> Component.literal("Skins: " + String.join(", ", names)), false);
		return names.size();
	}

	private static int set(CommandContext<CommandSourceStack> ctx, ServerPlayer target) throws CommandSyntaxException {
		String requested = StringArgumentType.getString(ctx, "skin");
		String skin = ForcedSkin.findSkinName(requested);
		if (skin == null) {
			ctx.getSource().sendFailure(Component.literal("There's no skin called '" + requested + "'. Try /skin list."));
			return 0;
		}
		String name = target.getGameProfile().name();
		ForcedSkin.setChosenSkin(name, skin);
		boolean self = target == ctx.getSource().getPlayer();
		ctx.getSource().sendSuccess(() -> Component.literal(self
				? "Your skin is now '" + skin + "'. Rejoin to see it."
				: name + "'s skin is now '" + skin + "'. It shows up when they rejoin."), true);
		return 1;
	}

	private static int clear(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
		String name = target.getGameProfile().name();
		ForcedSkin.setChosenSkin(name, null);
		boolean self = target == ctx.getSource().getPlayer();
		ctx.getSource().sendSuccess(() -> Component.literal(self
				? "Your skin is cleared. Rejoin to see it."
				: name + "'s skin is cleared. It shows up when they rejoin."), true);
		return 1;
	}
}
