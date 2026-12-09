# AutoModpack – Fork mit Player Exclude

Dieser Fork von [AutoModpack](https://github.com/Skidamek/AutoModpack) (Skidamek und Mitwirkende, LGPL-3.0) ergänzt genau eine Funktion: **Player Exclude**. Spieler, deren UUID in einer Liste steht, bekommen beim Join **kein Modpack**: keinen Download, keine Synchronisierung und keinen Kick wegen fehlendem AutoModpack. Für alle anderen Spieler verhält sich der Server **exakt wie das Original**.

Fork-Repository: https://github.com/QuasarHafen/automodpack-player-exclude
Upstream-Basis: `Skidamek/AutoModpack` `main` @ `ad3261aab5d390a776c81862f18f8dad34717776` (Versionsnummer `5.0.0-rc.7`, aber Protokollstand **nach** dem Release `v5.0.0-rc.7`)
Fork-Stand: `5.0.0-rc.7+player-exclude.1`

## Unterschied zum Original

| | Original | Fork |
|---|---|---|
| Spieler auf der Ausschlussliste | wie alle anderen | kein CONNECT-Login-Query, kein Download-Secret, kein Sync, kein Kick wegen fehlendem AutoModpack |
| Alle anderen Spieler | – | unverändert |
| Whitelist, Bans, Online-Mode/Proxy, Fabric-Registry-Sync, Zertifikate, Secrets-Prüfung | – | unverändert |
| Client | – | braucht **denselben Protokollstand** wie der Server. Das Modrinth-Release `5.0.0-rc.7` reicht für **diesen** Branch **nicht** (siehe unten) |

> **Wichtig – Client-Kompatibilität:** Dieser Branch basiert auf Upstream-`main` @ `ad3261aa`, 257 Commits **nach** dem Release `v5.0.0-rc.7` (`2d310dd8`). Seit `92c3e887` nutzt der Login das neue Paket `automodpack:connect` mit `WIRE_CONTRACT_VERSION`. Clients mit dem Modrinth-Release `5.0.0-rc.7` kennen es nicht. Der Server fällt dann auf den alten Handshake zurück und kickt sie mit `AutoModpack version mismatch. This server runs 5.0.0-rc.7 …` (Test M1). Upstream-`ad3261aa` ohne Fork verhält sich genauso. Für Server, deren Spieler das Modrinth-rc.7 nutzen, ist der Branch `feature/player-exclude-rc7` gedacht.

Geändert sind nur Serverteile. Clients brauchen ein AutoModpack mit demselben Login-Protokoll wie der Server, also einen Build vom selben Upstream-Stand, zum Beispiel diesen Fork. Mod-ID (`automodpack_mod`) und Mod-Version (`5.0.0-rc.7`) sind absichtlich gleich wie im Original, weil Clients die Server-Version exakt vergleichen und auf Modrinth nachschlagen (`JoinVersionPolicy`, `SelfUpdater`). Ein Versionszusatz würde jeden normalen Client ins Leere schicken. Den Fork erkennt man an der Mod-Beschreibung und an den Log-Zeilen `Player Exclude: …`.

## Unterstützte Versionen

| | Version |
|---|---|
| Minecraft | 26.3 (Stonecutter-Target `26.3-fabric`) |
| Fabric Loader | 0.20.1 (Build-Version, siehe `stonecutter.properties.toml`) |
| Fabric API | AutoModpack braucht sie nicht. Getestet wurde die Login-Reihenfolge gegen `fabric-networking-api-v1` 6.4.4 (Fabric API 0.169.0+26.3) |
| Java | 25 (Build und Server) |

Andere Targets aus dem Upstream-Repo enthalten den Code ebenfalls, geprüft ist aber nur 26.3.

## Installation

Auf dem **Server**: Das AutoModpack-Jar in `mods/` durch das Fork-Jar ersetzen. **Clients** brauchen ein AutoModpack mit demselben Login-Protokoll (siehe „Client-Kompatibilität“ oben). Clients mit dem Modrinth-Release `5.0.0-rc.7` werden von diesem Branch gekickt.

## Konfiguration

In `automodpack/server.toml` steht nach dem ersten Start mit dem Fork am Ende der Datei:

```toml
[player-exclude]
# Player UUIDs (with dashes) that never get the modpack: no sync, no download secret, no kick for a missing AutoModpack. Whitelist, bans and registry sync still apply. Example: uuids = ["069a79f4-44e9-4726-a5be-fca90e38aaf5"] # name as a comment only
uuids = []
```

Beispiel mit zwei ausgeschlossenen Spielern (Namen nur als Kommentar, sie werden **nie** verglichen):

```toml
[player-exclude]
uuids = [
	"069a79f4-44e9-4726-a5be-fca90e38aaf5", # Notch
	"853c80ef-3c37-49fd-aa49-938b674adae6", # jeb_
]
```

Regeln:

- **Nur UUIDs**, in der Schreibweise mit Bindestrichen. Groß-/Kleinschreibung und Leerzeichen am Rand sind egal.
- **Leere oder fehlende Liste** = Verhalten wie im Original. Ältere `server.toml` ohne den Abschnitt funktionieren weiter. Beim nächsten Speichern ergänzt AutoModpack den Abschnitt, alle übrigen Werte bleiben erhalten.
- **Ungültige Einträge** (Tippfehler, Namen, UUIDs ohne Bindestriche) brechen **nie** etwas ab. Sie werden beim Start und beim Reload als Warnung geloggt (`Player Exclude: ignoring invalid [player-exclude] uuids entry '…'`) und ignoriert. Sie bleiben in der Datei stehen, bis du sie korrigierst. Dasselbe gilt für Kommentare in der Liste.
- **Eine kaputte `server.toml`** (TOML-Syntaxfehler, zum Beispiel eine fehlende `]`) verhindert wie im Original den Start bzw. den Reload. Das ist Upstream-Verhalten und bleibt absichtlich so.
- **Änderungen übernehmen:** `/automodpack config reload` oder Neustart. Die neue Liste gilt ab dem nächsten Join. Download-Secrets frisch ausgeschlossener Spieler werden beim Reload sofort widerrufen.

### Zusammenspiel mit `require-modpack`

- `require-modpack = true` (Standard): Normale Spieler ohne AutoModpack werden wie gewohnt gekickt. Spieler auf der Liste werden **nicht** wegen fehlendem AutoModpack gekickt. Das ist die einzige gewollte Ausnahme und im Code kommentiert (`ConnectS2CPacket`, `// Player Exclude: …`).
- `require-modpack = false`: Das Pack ist für alle optional. Spieler auf der Liste bekommen nicht einmal das Angebot. Der Chat-Hinweis „Install the AutoModpack mod …“ (`[nag]`) wird ihnen nicht geschickt.

### Download-Host und Secrets

- Spieler auf der Liste bekommen beim Join **kein** Download-Secret.
- Secrets, die sie von früher noch haben, werden beim **Serverstart**, beim **Reload** und bei **jedem Join** widerrufen. Auch der Sync beim Spielstart (`update-selected-modpack-on-launch` im Client) wird dann vom Host abgelehnt. Der Client startet in dem Fall einfach mit seinem lokalen Stand.
- Das gilt nur bei `[secrets] validate = true` (Standard). Bei `validate = false` liefert der Host an jeden aus. Der Fork warnt dann im Log, dass Spieler auf der Liste zwar keinen Sync beim Join bekommen, am Herunterladen aber nicht gehindert werden.
- Dateien aus `/automodpack host bootstrap install` enthalten ein Provisioning-Secret, das unabhängig von dieser Liste funktioniert. **Gib Spielern auf der Liste keine solche Datei.**

## UUID herausfinden – Online-Mode und Proxy

In die Liste gehört die UUID, die **AutoModpack beim Login sieht**. Bei normalen Accounts ist das die Mojang-UUID.

**Hinter Velocity mit FabricProxy-Lite ist das nur mit `hackEarlySend = true` gesichert.** FabricProxy-Lite setzt die weitergeleitete Mojang-UUID sonst erst *nach* der AutoModpack-Prüfung. AutoModpack sieht dann die Offline-UUID (`OfflinePlayer:<Name>`, UUID-Version 3), und Mojang-UUIDs in der Liste können nicht greifen. Belegt ist das mit dem dekompilierten 26.3-`ServerLoginPacketListenerImpl` (`handleHello`, `tick`), dem Mixin `ServerLoginNetworkHandlerMixin` von AutoModpack und `ServerLoginPacketListenerImplMixin` von Fabric API. Der Fork erkennt diesen Fall: Ist die Liste nicht leer und kommt beim Login eine Version-3-UUID an, steht **einmal pro Serverstart** im Log:

```
Player Exclude: the AutoModpack login sees an offline UUID (<uuid> for <name>), so Mojang UUIDs in [player-exclude] uuids cannot match. Behind Velocity with FabricProxy-Lite set hackEarlySend = true in config/FabricProxy-Lite.toml. ...
```

So findest du die richtige UUID:

- `usercache.json` im Serververzeichnis (Name → UUID der Spieler, die schon einmal online waren),
- Dateinamen in `world/playerdata/<uuid>.dat`,
- [NameMC](https://namemc.com) oder die Mojang-API (Mojang-UUID per Name),
- für Spieler, die schon auf der Liste stehen: die Log-Zeile beim Join (siehe unten).

Die Vanilla-Zeile `UUID of player … is …` erscheint nur beim direkten Online-Mode-Login und fehlt hinter Velocity.

### Log beim Join eines ausgeschlossenen Spielers

```
Player Exclude: skipping modpack sync for <Name> (<UUID>)
```

## Hinweise für Spieler auf der Liste

- **Deine Mods musst du selbst pflegen.** Du brauchst dieselben Mods in passenden Versionen wie der Server. Frag die Server-Admins nach der aktuellen Modliste.
- **Du hast AutoModpack installiert?** Kein Problem, du wirst beim Join nicht gekickt und nichts wird heruntergeladen. Ein Modpack, das du **früher** von diesem Server geladen hast, bleibt in deiner Instanz aber aktiv und wird bei jedem Start geladen. Zum Abschalten: im Mehrspieler-Menü auf **„Modpacks“** klicken und das Pack deaktivieren bzw. entfernen. Oder eine Instanz ohne dieses Pack nutzen.
- **Alternative ohne Ausschluss:** Wenn du nur einzelne Mods in einer eigenen Version willst, reicht vielleicht `pinned-mod-ids` in deiner `automodpack/client.toml`. AutoModpack synchronisiert dann weiter, lädt für diese Mod-IDs aber deine eigene Jar aus `mods/` (siehe [Client-Konfiguration](docs/configuration/client-config.mdx#pinned-mods)).

## Einschränkungen

- **Es gibt keinen vollständigen Mod-Abgleich.** Fabric prüft nicht allgemein auf „gleiche Mod-Liste, gleiche Versionen“. Sicher abgelehnt werden nur Clients, denen Registry-Einträge fehlen, also Blöcke, Items oder Biome (Fabric-Registry-Sync). Abweichende Mod-Versionen oder fehlende reine Logik- oder Client-Mods können zu Desyncs oder Fehlern im Spiel führen. Dafür ist der ausgeschlossene Spieler selbst verantwortlich.
- Hinter Velocity mit FabricProxy-Lite funktioniert der Ausschluss nur mit `hackEarlySend = true` (siehe oben).
- Unter Minecraft 26.4 heißt das Profil-Feld im Login anders (`resolvedUserProfile`). Vor einem Wechsel auf 26.4 muss die UUID-Frage dort neu geprüft werden.

## Bauen

Voraussetzung: JDK 25 (`JAVA_HOME`). Gradle lädt weitere Toolchains (JDK 17/21) selbst herunter.

```bash
# Linux / macOS
./gradlew :core:test
./gradlew build -x test -Pautomodpack.targets=26.3-fabric
```

```bat
:: Windows
gradlew.bat :core:test
gradlew.bat build -x test -Pautomodpack.targets=26.3-fabric
```

Das installierbare Jar liegt danach unter `merged/automodpack-5.0.0-rc.7.jar`. Für die Auslieferung kannst du es in `automodpack-5.0.0-rc.7+player-exclude.1.jar` umbenennen, Fabric ist der Dateiname egal. `stonecutter active` in `stonecutter.gradle.kts` muss dafür nicht umgestellt werden.

**Windows mit Smart App Control bzw. WDAC:** Der Build entpackt die native Bibliothek `zstd-jni` nach `%TEMP%`, und die Anwendungssteuerung kann sie blockieren (`Eine Anwendungssteuerungsrichtlinie hat diese Datei blockiert`). Dann unter Linux, in WSL oder über GitHub Actions bauen.

## Upstream-Updates einspielen

```bash
git fetch upstream
git checkout feature/player-exclude
git merge upstream/main        # oder: git rebase upstream/main
./gradlew :core:test
```

Alle Eingriffe in Upstream-Dateien sind mit `// Player Exclude:` markiert und bewusst klein gehalten:

| Datei | Änderung |
|---|---|
| `core/.../config/ServerConfigJsons.java` | Feld `playerExcludeUuids` |
| `core/.../config/TomlConfigs.java` | letzte Zeile in `SERVER_FIELDS` (`[player-exclude] uuids`) |
| `src/.../networking/packet/ConnectS2CPacket.java` | Prüfung nach Whitelist/Bans, vor `sendConnect` |
| `core/.../host/HostCommands.java` | Secrets beim Reload widerrufen |
| `core/.../protocol/netty/NettyServer.java` | Secrets beim Host-Start widerrufen |
| `core/src/test/.../ConfigMigrationGoldenTest.java` | erwartete Ausgaben um den `[player-exclude]`-Block ergänzt |
| `gradle.properties` | Fork-Hinweis in `mod.description` |

Neu sind `core/.../auth/PlayerExcludeList.java` und `core/src/test/.../auth/PlayerExcludeListTest.java`. Bei Konflikten in `TomlConfigs.SERVER_FIELDS` muss die `player-exclude`-Zeile die **letzte** bleiben, sonst ändern sich die Golden-Tests stärker. Nach dem Merge zusätzlich prüfen, ob `ConnectS2CPacket.sendOnReady` noch dieselbe Reihenfolge hat (Whitelist/Bans → `sendConnect`).

## Fehlersuche

| Problem | Ursache / Lösung |
|---|---|
| Spieler auf der Liste wird trotzdem synchronisiert | Steht `Player Exclude: skipping …` im Log? Wenn nicht: falsche UUID in der Liste, oder AutoModpack sieht hinter Velocity die Offline-UUID (Warnung im Log, `hackEarlySend = true` setzen). Reload vergessen? |
| Spieler auf der Liste lädt beim Spielstart ein altes Pack | Das Pack liegt lokal im Client und ist aktiv. Im Client unter „Modpacks“ deaktivieren (siehe oben). |
| Spieler auf der Liste wird gekickt | Ein Kick wegen AutoModpack kommt dann nicht vom Fork. Prüfe die Meldung: Whitelist, Bans oder Registry-Mismatch (siehe unten). |
| Registry-Mismatch-Meldung (fehlende Blöcke/Items) | Beim Spieler fehlt eine Mod mit Inhalten. Das ist gewollt, Fabric-Registry-Sync bleibt aktiv. Der Spieler muss die Mod installieren. |
| Warnung `ignoring invalid [player-exclude] uuids entry` | Tippfehler oder Name statt UUID. Korrigieren und `/automodpack config reload`. |
| Server startet nach Änderung nicht | TOML-Syntaxfehler in `server.toml` (Upstream-Verhalten). Datei prüfen, zum Beispiel Kommas und Klammern in der Liste. |

## Lizenz

AutoModpack: Copyright (c) Skidamek und Mitwirkende, lizenziert unter der **GNU Lesser General Public License v3.0** (siehe [LICENSE](LICENSE)). Dieser Fork steht unter derselben Lizenz. Änderungen gegenüber dem Original: Funktion Player Exclude, siehe Tabelle unter „Upstream-Updates einspielen“ und die Commits `Player Exclude: …` auf `feature/player-exclude`.
