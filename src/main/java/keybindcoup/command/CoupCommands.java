package keybindcoup.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import keybindcoup.KeybindCoup;
import keybindcoup.RoundManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * The {@code /coup} command tree (spec section 13), with the aliases
 * {@code /keybindcoup} and {@code /kbc}.
 *
 * <p>M1 skeleton: only {@code /coup status} is implemented. Vote, timer, keys,
 * config and history subcommands land in later milestones.</p>
 */
public final class CoupCommands {
	private static final String[] ROOT_ALIASES = { "coup", "keybindcoup", "kbc" };

	private CoupCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			for (String alias : ROOT_ALIASES) {
				dispatcher.register(Commands.literal(alias).then(status()));
			}
		});
	}

	private static LiteralArgumentBuilder<CommandSourceStack> status() {
		return Commands.literal("status").executes(context -> {
			CommandSourceStack source = context.getSource();
			RoundManager rounds = KeybindCoup.roundManager();
			source.sendSuccess(() -> Component.literal("Keybind Coup - round " + rounds.roundId()
					+ " - phase: " + rounds.phase() + " - time left: n/a"), false);
			source.sendSuccess(() -> Component.literal("Your vote: none - current binding: default (no mutation active)"), false);
			return 1;
		});
	}
}