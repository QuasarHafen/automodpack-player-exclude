package pl.skidam.automodpack_core.auth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import pl.skidam.automodpack_core.config.ServerConfigJsons.ServerConfigFieldsV3;
import pl.skidam.automodpack_core.config.ServerConfigStore;

/**
 * Player Exclude (fork feature): players whose UUID is listed in {@code [player-exclude] uuids} of {@code server.toml}
 * never get the modpack. The login sends them no CONNECT query, so they get no download secret, no sync and no kick for
 * a missing AutoModpack; every other login check (whitelist, bans, registry sync) still runs. Download secrets they hold
 * from before are revoked, so a launch-time sync cannot pull the pack either.
 *
 * <p>
 * Matching is by UUID only; names are never matched. Entries must be dashed UUIDs, case-insensitive, surrounding
 * whitespace ignored. An invalid entry is logged and skipped, it never fails anything. The config keeps the raw strings;
 * parsing happens here, once per loaded config.
 */
public final class PlayerExcludeList {
	private static final Logger LOGGER = LogManager.getLogger(PlayerExcludeList.class);
	private static final Pattern DASHED_UUID = Pattern
			.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
	/** {@code UUID.nameUUIDFromBytes("OfflinePlayer:" + name)} yields version 3; Mojang account UUIDs are version 4. */
	private static final int OFFLINE_UUID_VERSION = 3;

	public static final PlayerExcludeList EMPTY = new PlayerExcludeList(Set.of(), List.of());

	private static final AtomicBoolean OFFLINE_WARNED = new AtomicBoolean();
	private static volatile Parsed cached;

	private final Set<UUID> uuids;
	private final List<String> invalidEntries;

	private record Parsed(List<String> source, PlayerExcludeList list) {}

	private PlayerExcludeList(Set<UUID> uuids, List<String> invalidEntries) {
		this.uuids = uuids;
		this.invalidEntries = invalidEntries;
	}

	/** Pure parse: no logging, no config, no I/O. A null or empty list excludes nobody. */
	public static PlayerExcludeList parse(List<String> raw) {
		if (raw == null || raw.isEmpty()) return EMPTY;
		Set<UUID> uuids = new LinkedHashSet<>();
		List<String> invalid = new ArrayList<>();
		for (String entry : raw) {
			String candidate = entry == null ? "" : entry.trim().toLowerCase(Locale.ROOT);
			if (DASHED_UUID.matcher(candidate).matches()) uuids.add(UUID.fromString(candidate));
			else invalid.add(entry);
		}
		return new PlayerExcludeList(Collections.unmodifiableSet(uuids), Collections.unmodifiableList(invalid));
	}

	public boolean isExcluded(UUID uuid) {
		return uuid != null && uuids.contains(uuid);
	}

	public boolean isEmpty() {
		return uuids.isEmpty();
	}

	public Set<UUID> uuids() {
		return uuids;
	}

	public List<String> invalidEntries() {
		return invalidEntries;
	}

	/**
	 * The parsed list of this config document. A reload installs a new document with a new list, so warnings about
	 * invalid entries are logged once per load instead of on every join.
	 */
	static PlayerExcludeList forConfig(ServerConfigFieldsV3 config) {
		List<String> source = config == null ? null : config.playerExcludeUuids;
		Parsed current = cached;
		if (current != null && current.source() == source) return current.list();
		PlayerExcludeList list = parse(source);
		for (String invalid : list.invalidEntries()) {
			LOGGER.warn(
					"Player Exclude: ignoring invalid [player-exclude] uuids entry '{}': expected a dashed UUID such as 069a79f4-44e9-4726-a5be-fca90e38aaf5",
					invalid);
		}
		cached = new Parsed(source, list);
		return list;
	}

	/** Server start and config reload: revoke the download secrets of every excluded player. */
	public static void revokeSecrets(ServerConfigFieldsV3 config) {
		revokeSecrets(config, SecretsStore::removeHostSecret);
	}

	static int revokeSecrets(ServerConfigFieldsV3 config, Consumer<String> revoke) {
		PlayerExcludeList list = forConfig(config);
		if (list.isEmpty()) return 0;
		for (UUID uuid : list.uuids()) revoke.accept(uuid.toString());
		LOGGER.info("Player Exclude: {} excluded player(s); their download secrets are revoked", list.uuids().size());
		if (!config.validateSecrets) {
			LOGGER.warn(
					"Player Exclude: [secrets] validate is false, so the modpack host serves anyone; excluded players get no sync on join but are not blocked from downloading");
		}
		return list.uuids().size();
	}

	/**
	 * The login hook: true when this player is excluded and the AutoModpack handshake must be skipped. Logs the name and
	 * the UUID the login presented, and revokes that player's download secret.
	 */
	public static boolean skipSync(UUID seen, String playerName) {
		return skipSync(ServerConfigStore.current(), seen, playerName, SecretsStore::removeHostSecret);
	}

	static boolean skipSync(ServerConfigFieldsV3 config, UUID seen, String playerName, Consumer<String> revoke) {
		PlayerExcludeList list = forConfig(config);
		if (list.isEmpty() || seen == null) return false;
		if (seen.version() == OFFLINE_UUID_VERSION && OFFLINE_WARNED.compareAndSet(false, true)) {
			LOGGER.warn(
					"Player Exclude: the AutoModpack login sees an offline UUID ({} for {}), so Mojang UUIDs in [player-exclude] uuids cannot match. Behind Velocity with FabricProxy-Lite set hackEarlySend = true in config/FabricProxy-Lite.toml. This warning is logged once per server start.",
					seen, playerName);
		}
		if (!list.isExcluded(seen)) return false;
		LOGGER.info("Player Exclude: skipping modpack sync for {} ({})", playerName, seen);
		revoke.accept(seen.toString());
		return true;
	}

	/** Tests only: forget the once-per-start offline warning. */
	static boolean resetOfflineWarning() {
		return OFFLINE_WARNED.getAndSet(false);
	}
}
