package keybindcoup;

import keybindcoup.command.CoupCommands;
import keybindcoup.config.ServerConfig;
import net.fabricmc.api.ModInitializer;

import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class KeybindCoup implements ModInitializer {
	public static final String MOD_ID = "keybind-coup";

	// This logger is used to write text to the console and the log file.
	// It is considered best practice to use your mod id as the logger's name.
	// That way, it's clear which mod wrote info, warnings, and errors.
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static ServerConfig config;
	private static RoundManager roundManager;

	@Override
	public void onInitialize() {
		// This code runs as soon as Minecraft is in a mod-load-ready state.
		// However, some things (like resources) may still be uninitialized.
		// Proceed with mild caution.
		config = ServerConfig.load();
		LOGGER.info("Loaded server config from {}", ServerConfig.path());

		roundManager = new RoundManager();
		CoupCommands.register();

		LOGGER.info("Keybind Coup initialized: phase {}, round {}", roundManager.phase(), roundManager.roundId());
	}

	public static ServerConfig config() {
		return config;
	}

	public static RoundManager roundManager() {
		return roundManager;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}