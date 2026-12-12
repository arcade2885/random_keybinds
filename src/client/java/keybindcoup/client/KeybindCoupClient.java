package keybindcoup.client;

import keybindcoup.KeybindCoup;
import net.fabricmc.api.ClientModInitializer;

public class KeybindCoupClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// This entrypoint is suitable for setting up client-specific logic, such as rendering.
		KeybindCoup.LOGGER.info("Keybind Coup client initialized");
	}
}