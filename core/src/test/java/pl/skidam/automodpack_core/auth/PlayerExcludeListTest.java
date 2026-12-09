package pl.skidam.automodpack_core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pl.skidam.automodpack_core.Constants;
import pl.skidam.automodpack_core.config.ConfigTools;
import pl.skidam.automodpack_core.config.ReconfConfigs;
import pl.skidam.automodpack_core.config.ServerConfigJsons.ServerConfigFieldsV3;

/** Player Exclude (fork feature): parsing, the server.conf field, secret revocation and the login decision. */
class PlayerExcludeListTest {
	private static final String NOTCH = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
	private static final String JEB = "853c80ef-3c37-49fd-aa49-938b674adae6";
	private static final UUID OFFLINE_STEVE = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(StandardCharsets.UTF_8));

	@TempDir
	Path dir;

	@AfterEach
	void resetWarning() {
		PlayerExcludeList.resetOfflineWarning();
	}

	private Path serverConfig() {
		return dir.resolve("server.conf");
	}

	// 1. empty list / 2. missing field

	@Test
	void emptyOrNullListExcludesNobody() {
		assertSame(PlayerExcludeList.EMPTY, PlayerExcludeList.parse(List.of()));
		assertSame(PlayerExcludeList.EMPTY, PlayerExcludeList.parse(null));
		assertFalse(PlayerExcludeList.parse(List.of()).isExcluded(UUID.fromString(NOTCH)));
		assertFalse(PlayerExcludeList.parse(List.of(NOTCH)).isExcluded(null));
	}

	@Test
	void defaultConfigHasAnEmptyList() {
		assertTrue(new ServerConfigFieldsV3().playerExcludeUuids.isEmpty());
	}

	@Test
	void freshConfigCarriesTheEmptyKeyWithItsComment() throws IOException {
		ReconfConfigs.readOrCreate(serverConfig(), ServerConfigFieldsV3.class, ServerConfigFieldsV3::new);
		String text = Files.readString(serverConfig(), StandardCharsets.UTF_8);
		assertTrue(text.contains("# player UUIDs (with dashes) that never get the modpack"), text);
		assertTrue(text.contains("player-exclude-uuids: []"), text);
	}

	@Test
	void existingConfWithoutTheKeyReadsEmptyAndKeepsEveryOtherValue() throws IOException {
		Files.writeString(serverConfig(), "# my server\nrequire-modpack: false # keep\nnag-message: \"custom nag\"\n", StandardCharsets.UTF_8);

		ServerConfigFieldsV3 config = ReconfConfigs.readOrCreate(serverConfig(), ServerConfigFieldsV3.class, ServerConfigFieldsV3::new);
		assertTrue(config.playerExcludeUuids.isEmpty());
		assertFalse(config.requireModpack);
		assertEquals("custom nag", config.nagMessage);

		String saved = Files.readString(serverConfig(), StandardCharsets.UTF_8);
		assertTrue(saved.contains("# my server\n"), saved);
		assertTrue(saved.contains("require-modpack: false # keep"), saved);
		assertTrue(saved.contains("nag-message: \"custom nag\""), saved);
		assertTrue(saved.contains("player-exclude-uuids: []"), saved);
	}

	// 3. not listed / 4. listed / 5. several

	@Test
	void matchesListedUuidsOnly() {
		PlayerExcludeList list = PlayerExcludeList.parse(List.of(NOTCH, JEB));
		assertTrue(list.isExcluded(UUID.fromString(NOTCH)));
		assertTrue(list.isExcluded(UUID.fromString(JEB)));
		assertFalse(list.isExcluded(UUID.randomUUID()));
		assertEquals(2, list.uuids().size());
		assertTrue(list.invalidEntries().isEmpty());
	}

	// 6. invalid entries

	@Test
	void invalidEntriesAreReportedAndSkippedWhileValidOnesStillCount() {
		List<String> raw = Arrays.asList("abc", "", null, "069a79f444e94726a5befca90e38aaf5", "Notch", "1-1-1-1-1", NOTCH + "x", JEB);
		PlayerExcludeList list = PlayerExcludeList.parse(raw);
		assertEquals(Set.of(UUID.fromString(JEB)), list.uuids());
		assertEquals(Arrays.asList("abc", "", null, "069a79f444e94726a5befca90e38aaf5", "Notch", "1-1-1-1-1", NOTCH + "x"), list.invalidEntries());
	}

	// 7. case and whitespace

	@Test
	void caseAndSurroundingWhitespaceAreIgnored() {
		PlayerExcludeList list = PlayerExcludeList.parse(List.of("  " + NOTCH.toUpperCase() + "\t", " " + JEB + " "));
		assertTrue(list.isExcluded(UUID.fromString(NOTCH)));
		assertTrue(list.isExcluded(UUID.fromString(JEB)));
		assertTrue(list.invalidEntries().isEmpty());
	}

	@Test
	void duplicatesCollapse() {
		assertEquals(1, PlayerExcludeList.parse(List.of(NOTCH, NOTCH.toUpperCase())).uuids().size());
	}

	// 8. broken config file: upstream behaviour is unchanged (the read fails, the server does not start)

	@Test
	void brokenConfStillFailsTheReadLikeUpstream() throws IOException {
		Files.writeString(serverConfig(), "player-exclude-uuids: [\"" + NOTCH + "\"\n", StandardCharsets.UTF_8);
		assertThrows(ConfigTools.ConfigException.class, () -> ReconfConfigs.read(serverConfig(), ServerConfigFieldsV3.class));
	}

	@Test
	void invalidEntriesInAValidFileNeverFailTheRead() throws IOException {
		Files.writeString(serverConfig(), "player-exclude-uuids: [\"nope\", \"" + NOTCH + "\"]\n", StandardCharsets.UTF_8);
		ServerConfigFieldsV3 config = ReconfConfigs.read(serverConfig(), ServerConfigFieldsV3.class).orElseThrow();
		assertEquals(List.of("nope", NOTCH), config.playerExcludeUuids);
		assertTrue(PlayerExcludeList.forConfig(config).isExcluded(UUID.fromString(NOTCH)));
	}

	@Test
	void unquotedUuidsReadAsStrings() throws IOException {
		Files.writeString(serverConfig(), "player-exclude-uuids: [" + NOTCH + ", " + JEB + "]\n", StandardCharsets.UTF_8);
		ServerConfigFieldsV3 config = ReconfConfigs.read(serverConfig(), ServerConfigFieldsV3.class).orElseThrow();
		assertEquals(List.of(NOTCH, JEB), config.playerExcludeUuids);
	}

	// Roundtrip: the raw list and invalid entries survive a save; a reload saves the file

	@Test
	void saveKeepsTheRawEntriesIncludingInvalidOnes() throws IOException {
		Files.writeString(serverConfig(), "player-exclude-uuids: [\"" + NOTCH + "\", \"not-a-uuid\"]\n", StandardCharsets.UTF_8);

		ServerConfigFieldsV3 config = ReconfConfigs.read(serverConfig(), ServerConfigFieldsV3.class).orElseThrow();
		assertEquals(List.of(NOTCH, "not-a-uuid"), config.playerExcludeUuids);
		ReconfConfigs.save(serverConfig(), config, ServerConfigFieldsV3.class, ServerConfigFieldsV3::new);

		assertEquals(List.of(NOTCH, "not-a-uuid"), ReconfConfigs.read(serverConfig(), ServerConfigFieldsV3.class).orElseThrow().playerExcludeUuids);
	}

	// Upstream rc.7 rewrites every array on save (ReconfConfigs.setArrays): comments inside the list and behind it are
	// dropped, the values survive. Comment lines above the key are kept, so that is where names belong.
	@Test
	void multiLineListValuesAndTheCommentLinesAboveTheKeySurviveASave() throws IOException {
		String original = "# " + NOTCH + " = Notch\n# not-a-uuid = typo, fix later\nplayer-exclude-uuids: [\n  \"" + NOTCH + "\" # Notch\n  \"not-a-uuid\"\n]\n";
		Files.writeString(serverConfig(), original, StandardCharsets.UTF_8);

		ServerConfigFieldsV3 config = ReconfConfigs.read(serverConfig(), ServerConfigFieldsV3.class).orElseThrow();
		assertEquals(List.of(NOTCH, "not-a-uuid"), config.playerExcludeUuids);
		ReconfConfigs.save(serverConfig(), config, ServerConfigFieldsV3.class, ServerConfigFieldsV3::new);

		String saved = Files.readString(serverConfig(), StandardCharsets.UTF_8);
		assertTrue(saved.contains("# " + NOTCH + " = Notch\n# not-a-uuid = typo, fix later\nplayer-exclude-uuids: ["), saved);
		assertEquals(List.of(NOTCH, "not-a-uuid"), ReconfConfigs.read(serverConfig(), ServerConfigFieldsV3.class).orElseThrow().playerExcludeUuids);
	}

	// Secret revocation (server start, reload)

	@Test
	void revokeSecretsRevokesEveryExcludedPlayerByLowercaseUuid() {
		ServerConfigFieldsV3 config = new ServerConfigFieldsV3();
		config.playerExcludeUuids = new ArrayList<>(List.of(NOTCH.toUpperCase(), "bad", JEB));
		List<String> revoked = new ArrayList<>();
		assertEquals(2, PlayerExcludeList.revokeSecrets(config, revoked::add));
		assertEquals(List.of(NOTCH, JEB), revoked);
	}

	@Test
	void revokeSecretsDoesNothingForAnEmptyList() {
		List<String> revoked = new ArrayList<>();
		assertEquals(0, PlayerExcludeList.revokeSecrets(new ServerConfigFieldsV3(), revoked::add));
		assertTrue(revoked.isEmpty());
	}

	@Test
	void revokeSecretsRemovesTheStoredSecretOfAnExcludedPlayer() throws IOException {
		ServerConfigFieldsV3 previous = Constants.serverConfig;
		Constants.serverConfig = new ServerConfigFieldsV3(); // SecretsCache.save prunes by the configured lifetime
		try {
			revokeAgainstARealStore();
		} finally {
			Constants.serverConfig = previous;
		}
	}

	private void revokeAgainstARealStore() {
		SecretsStore.SecretsCache store = new SecretsStore.SecretsCache(dir.resolve("secrets.json"));
		long now = System.currentTimeMillis() / 1000;
		store.save(NOTCH, new Secrets.Secret("notch-secret", now), "Notch");
		store.save(JEB, new Secrets.Secret("jeb-secret", now), "jeb_");
		ServerConfigFieldsV3 config = new ServerConfigFieldsV3();
		config.playerExcludeUuids = new ArrayList<>(List.of(NOTCH.toUpperCase()));

		assertEquals(1, PlayerExcludeList.revokeSecrets(config, store::removeByPlayer));

		assertEquals(null, store.bySecret("notch-secret"));
		assertTrue(store.bySecret("jeb-secret") != null);
	}

	@Test
	void reloadedConfigIsParsedAgain() {
		ServerConfigFieldsV3 first = new ServerConfigFieldsV3();
		first.playerExcludeUuids = new ArrayList<>(List.of(NOTCH));
		ServerConfigFieldsV3 reloaded = new ServerConfigFieldsV3();
		reloaded.playerExcludeUuids = new ArrayList<>(List.of(JEB));
		assertTrue(PlayerExcludeList.forConfig(first).isExcluded(UUID.fromString(NOTCH)));
		assertFalse(PlayerExcludeList.forConfig(reloaded).isExcluded(UUID.fromString(NOTCH)));
		assertTrue(PlayerExcludeList.forConfig(reloaded).isExcluded(UUID.fromString(JEB)));
	}

	// The login decision

	@Test
	void skipSyncOnlyForExcludedPlayersAndRevokesTheirSecret() {
		ServerConfigFieldsV3 config = new ServerConfigFieldsV3();
		config.playerExcludeUuids = new ArrayList<>(List.of(NOTCH));
		List<String> revoked = new ArrayList<>();

		assertTrue(PlayerExcludeList.skipSync(config, UUID.fromString(NOTCH), "Notch", revoked::add));
		assertEquals(List.of(NOTCH), revoked);

		assertFalse(PlayerExcludeList.skipSync(config, UUID.fromString(JEB), "jeb_", revoked::add));
		assertFalse(PlayerExcludeList.skipSync(config, null, "nobody", revoked::add));
		assertEquals(List.of(NOTCH), revoked);
	}

	@Test
	void skipSyncNeverTriggersWithAnEmptyList() {
		List<String> revoked = new ArrayList<>();
		assertFalse(PlayerExcludeList.skipSync(new ServerConfigFieldsV3(), UUID.fromString(NOTCH), "Notch", revoked::add));
		assertFalse(PlayerExcludeList.skipSync(null, UUID.fromString(NOTCH), "Notch", revoked::add));
		assertTrue(revoked.isEmpty());
	}

	@Test
	void offlineUuidWarningFiresOncePerStartAndOnlyWithANonEmptyList() {
		ServerConfigFieldsV3 empty = new ServerConfigFieldsV3();
		assertFalse(PlayerExcludeList.skipSync(empty, OFFLINE_STEVE, "Steve", uuid -> {}));
		assertFalse(PlayerExcludeList.resetOfflineWarning(), "an empty list must not warn");

		ServerConfigFieldsV3 config = new ServerConfigFieldsV3();
		config.playerExcludeUuids = new ArrayList<>(List.of(NOTCH));
		assertEquals(3, OFFLINE_STEVE.version());
		assertFalse(PlayerExcludeList.skipSync(config, OFFLINE_STEVE, "Steve", uuid -> {}));
		assertTrue(PlayerExcludeList.resetOfflineWarning(), "an offline UUID with a non-empty list must warn");

		assertFalse(PlayerExcludeList.skipSync(config, UUID.fromString(JEB), "jeb_", uuid -> {}));
		assertFalse(PlayerExcludeList.resetOfflineWarning(), "a Mojang (version 4) UUID must not warn");
	}

	@Test
	void anOfflineUuidThatIsListedIsStillExcluded() {
		ServerConfigFieldsV3 config = new ServerConfigFieldsV3();
		config.playerExcludeUuids = new ArrayList<>(List.of(OFFLINE_STEVE.toString()));
		assertTrue(PlayerExcludeList.skipSync(config, OFFLINE_STEVE, "Steve", uuid -> {}));
	}
}
