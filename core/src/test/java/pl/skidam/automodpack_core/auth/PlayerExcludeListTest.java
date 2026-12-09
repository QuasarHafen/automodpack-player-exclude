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

import pl.skidam.automodpack_core.config.ServerConfigJsons.ServerConfigFieldsV3;
import pl.skidam.automodpack_core.config.TomlConfigs;
import pl.skidam.automodpack_core.json.ConfigTools;

/** Player Exclude (fork feature): parsing, the server.toml field, secret revocation and the login decision. */
class PlayerExcludeListTest {
	private static final String NOTCH = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
	private static final String JEB = "853c80ef-3c37-49fd-aa49-938b674adae6";
	private static final UUID OFFLINE_STEVE = UUID
			.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(StandardCharsets.UTF_8));

	@TempDir
	Path dir;

	@AfterEach
	void resetWarning() {
		PlayerExcludeList.resetOfflineWarning();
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
	void existingTomlWithoutTheSectionReadsEmptyAndKeepsEveryOtherValue() throws IOException {
		Path file = dir.resolve("server.toml");
		Files.writeString(file, """
				require-modpack = false

				[nag]
				message = "custom nag"
				""", StandardCharsets.UTF_8);

		ServerConfigFieldsV3 config = TomlConfigs.read(file, ServerConfigFieldsV3.class).orElseThrow();
		assertTrue(config.playerExcludeUuids.isEmpty());
		assertFalse(config.requireModpack);
		assertEquals("custom nag", config.nagMessage);

		TomlConfigs.save(file, config, ServerConfigFieldsV3.class);
		String saved = Files.readString(file, StandardCharsets.UTF_8);
		assertTrue(saved.contains("require-modpack = false"), saved);
		assertTrue(saved.contains("message = \"custom nag\""), saved);
		assertTrue(saved.contains("[player-exclude]"), saved);
		assertTrue(saved.contains("uuids = []"), saved);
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
		List<String> raw = Arrays
				.asList("abc", "", null, "069a79f444e94726a5befca90e38aaf5", "Notch", "1-1-1-1-1", NOTCH + "x", JEB);
		PlayerExcludeList list = PlayerExcludeList.parse(raw);
		assertEquals(Set.of(UUID.fromString(JEB)), list.uuids());
		assertEquals(
				Arrays.asList("abc", "", null, "069a79f444e94726a5befca90e38aaf5", "Notch", "1-1-1-1-1", NOTCH + "x"),
				list.invalidEntries());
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
	void brokenTomlStillFailsTheReadLikeUpstream() throws IOException {
		Path file = dir.resolve("server.toml");
		Files.writeString(file, "[player-exclude]\nuuids = [\"" + NOTCH + "\"\n", StandardCharsets.UTF_8);
		assertThrows(ConfigTools.ConfigException.class, () -> TomlConfigs.read(file, ServerConfigFieldsV3.class));
	}

	@Test
	void invalidEntriesInAValidFileNeverFailTheRead() throws IOException {
		Path file = dir.resolve("server.toml");
		Files.writeString(file, "[player-exclude]\nuuids = [\"nope\", \"" + NOTCH + "\"]\n", StandardCharsets.UTF_8);
		ServerConfigFieldsV3 config = TomlConfigs.read(file, ServerConfigFieldsV3.class).orElseThrow();
		assertEquals(List.of("nope", NOTCH), config.playerExcludeUuids);
		assertTrue(PlayerExcludeList.forConfig(config).isExcluded(UUID.fromString(NOTCH)));
	}

	// Roundtrip: the raw list, admin comments and invalid entries survive a save

	@Test
	void saveKeepsCommentsAndInvalidEntries() throws IOException {
		Path file = dir.resolve("server.toml");
		String original = """
				[player-exclude]
				uuids = [
					"%s", # Notch
					"not-a-uuid", # typo, fix later
				]
				""".formatted(NOTCH);
		Files.writeString(file, original, StandardCharsets.UTF_8);

		ServerConfigFieldsV3 config = TomlConfigs.read(file, ServerConfigFieldsV3.class).orElseThrow();
		assertEquals(List.of(NOTCH, "not-a-uuid"), config.playerExcludeUuids);
		TomlConfigs.save(file, config, ServerConfigFieldsV3.class);

		String saved = Files.readString(file, StandardCharsets.UTF_8);
		assertTrue(saved.contains("\"" + NOTCH + "\", # Notch"), saved);
		assertTrue(saved.contains("\"not-a-uuid\", # typo, fix later"), saved);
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
		assertFalse(
				PlayerExcludeList.skipSync(new ServerConfigFieldsV3(), UUID.fromString(NOTCH), "Notch", revoked::add));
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
