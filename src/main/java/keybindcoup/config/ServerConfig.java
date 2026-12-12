package keybindcoup.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import keybindcoup.KeybindCoup;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Server-side configuration, persisted to {@code config/keybind-coup/server.json}
 * (spec section 12). Missing fields fall back to the defaults below; the file is
 * created on first load.
 */
public final class ServerConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int MIN_INTERVAL_SECONDS = 60;
	private static final int MAX_INTERVAL_SECONDS = 86400;

	@SerializedName("enabled")
	private boolean enabled = true;

	@SerializedName("min-players")
	private int minPlayers = 2;

	@SerializedName("interval-seconds")
	private int intervalSeconds = 300;

	@SerializedName("voting-seconds")
	private int votingSeconds = 20;

	@SerializedName("nomination-seconds")
	private int nominationSeconds = 5;

	@SerializedName("active-seconds")
	private int activeSeconds = 120;

	@SerializedName("ballot-size")
	private int ballotSize = 3;

	@SerializedName("quorum-fraction")
	private double quorumFraction = 0.5;

	@SerializedName("majority")
	private String majority = "plurality";

	@SerializedName("tie-break")
	private String tieBreak = "random";

	@SerializedName("tie-break-after-runoff")
	private String tieBreakAfterRunoff = "random";

	@SerializedName("runoff-seconds")
	private int runoffSeconds = 10;

	@SerializedName("early-close")
	private boolean earlyClose = true;

	@SerializedName("allow-player-proposals")
	private boolean allowPlayerProposals = true;

	@SerializedName("allow-unbind")
	private boolean allowUnbind = false;

	@SerializedName("unsafe-override")
	private boolean unsafeOverride = false;

	@SerializedName("restore-on-disconnect")
	private boolean restoreOnDisconnect = true;

	@SerializedName("show-live-results")
	private boolean showLiveResults = true;

	@SerializedName("announce-in-chat")
	private boolean announceInChat = true;

	@SerializedName("require-mod")
	private boolean requireMod = false;

	@SerializedName("blacklist-actions")
	private List<String> blacklistActions = List.of(
			"key.pause", "key.chat", "key.command",
			"key.screenshot", "key.togglePerspective", "key.fullscreen");

	@SerializedName("blacklist-keys")
	private List<String> blacklistKeys = List.of(
			"key.keyboard.escape", "key.keyboard.f1", "key.keyboard.f2",
			"key.keyboard.f3", "key.keyboard.f5", "key.keyboard.f11");

	@SerializedName("blacklist-mod-prefixes")
	private List<String> blacklistModPrefixes = List.of("key.keybind-coup.");

	@SerializedName("yieldable-mod-prefixes")
	private List<String> yieldableModPrefixes = List.of("key.essential.");

	@SerializedName("yieldable-mode")
	private String yieldableMode = "on-claim";

	public static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("keybind-coup").resolve("server.json");
	}

	/**
	 * Loads the config from disk. Creates the file with defaults when missing,
	 * falls back to defaults (without overwriting) when unreadable.
	 */
	public static ServerConfig load() {
		Path path = path();
		ServerConfig config = null;
		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path)) {
				config = GSON.fromJson(reader, ServerConfig.class);
			} catch (Exception e) {
				KeybindCoup.LOGGER.error("Could not read {}; falling back to defaults", path, e);
			}
		}
		if (config == null) {
			config = new ServerConfig();
			save(config);
		}
		config.clamp();
		return config;
	}

	/** Writes the config to disk as pretty-printed JSON. */
	public static void save(ServerConfig config) {
		Path path = path();
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(config));
		} catch (Exception e) {
			KeybindCoup.LOGGER.error("Could not write {}", path, e);
		}
	}

	/** Applies the clamps required by the spec (section 12). */
	private void clamp() {
		intervalSeconds = Math.clamp(intervalSeconds, MIN_INTERVAL_SECONDS, MAX_INTERVAL_SECONDS);
	}

	public boolean enabled() {
		return enabled;
	}

	public int minPlayers() {
		return minPlayers;
	}

	public int intervalSeconds() {
		return intervalSeconds;
	}

	public int votingSeconds() {
		return votingSeconds;
	}

	public int nominationSeconds() {
		return nominationSeconds;
	}

	public int activeSeconds() {
		return activeSeconds;
	}

	public int ballotSize() {
		return ballotSize;
	}

	public double quorumFraction() {
		return quorumFraction;
	}

	public String majority() {
		return majority;
	}

	public String tieBreak() {
		return tieBreak;
	}

	public String tieBreakAfterRunoff() {
		return tieBreakAfterRunoff;
	}

	public int runoffSeconds() {
		return runoffSeconds;
	}

	public boolean earlyClose() {
		return earlyClose;
	}

	public boolean allowPlayerProposals() {
		return allowPlayerProposals;
	}

	public boolean allowUnbind() {
		return allowUnbind;
	}

	public boolean unsafeOverride() {
		return unsafeOverride;
	}

	public boolean restoreOnDisconnect() {
		return restoreOnDisconnect;
	}

	public boolean showLiveResults() {
		return showLiveResults;
	}

	public boolean announceInChat() {
		return announceInChat;
	}

	public boolean requireMod() {
		return requireMod;
	}

	public List<String> blacklistActions() {
		return blacklistActions;
	}

	public List<String> blacklistKeys() {
		return blacklistKeys;
	}

	public List<String> blacklistModPrefixes() {
		return blacklistModPrefixes;
	}

	public List<String> yieldableModPrefixes() {
		return yieldableModPrefixes;
	}

	public String yieldableMode() {
		return yieldableMode;
	}
}