# AutoModpack – Fork mit Player Exclude (Basis: Release 5.0.0-rc.7)

Dieser Fork von [AutoModpack](https://github.com/Skidamek/AutoModpack) (Skidamek und Mitwirkende, LGPL-3.0) ergänzt genau eine Funktion: **Player Exclude**. Spieler, deren UUID in einer Liste steht, bekommen beim Join **kein Modpack**: keinen Download, keine Synchronisierung und keinen Kick wegen fehlendem AutoModpack. Für alle anderen Spieler verhält sich der Server **wie das Original-Release 5.0.0-rc.7**.

Fork-Repository: <https://github.com/QuasarHafen/automodpack-player-exclude>, Branch `feature/player-exclude-rc7`
Upstream-Basis: `Skidamek/AutoModpack` Tag `v5.0.0-rc.7` @ `2d310dd869d5b7e128206c6b3a02344c99dcf473`. Aus genau diesem Commit wurde das Modrinth-Release `5.0.0-rc.7` gebaut (Release-Workflow-Lauf 40123262096, Job „Build current main“).
Fork-Stand: `5.0.0-rc.7+player-exclude-rc7.1`

> Der ältere Branch `feature/player-exclude` basiert auf einem Upstream-Stand **nach** rc.7 mit neuem Login-Protokoll. Dort werden Clients mit dem Modrinth-rc.7 gekickt. Für Server, deren Spieler das Modrinth-Release nutzen, ist **dieser** Branch gedacht.

## Unterschied zum Original

| | Original rc.7 | Fork |
| --- | --- | --- |
| Spieler auf der Ausschlussliste | wie alle anderen | keine `automodpack:handshake`-Abfrage, kein `DATA`-Paket, kein Download-Secret, kein Sync, keine Versions-Synchronisierung des Clients, kein Kick wegen fehlendem AutoModpack, kein Chat-Hinweis (`nag`) |
| Alle anderen Spieler | – | unverändert |
| Whitelist, Bans, Online-Mode/Proxy, Fabric-Registry-Sync, Zertifikate, Secrets-Prüfung | – | unverändert |
| Client | – | **Ziel:** das originale Modrinth-AutoModpack `5.0.0-rc.7` reicht, weil Login-Protokoll und Versionsnummer gleich sind. **Noch ungeprüft**, der Nachweis ist Test M1. |

Mod-ID (`automodpack_mod`) und Mod-Version (`5.0.0-rc.7`) sind absichtlich gleich wie im Original. Der Server vergleicht die AutoModpack-Version des Clients exakt (`HandshakeS2CPacket`), und Clients schlagen die Server-Version auf Modrinth nach (`HandshakeC2SPacket.updateIfNeededMod`). Den Fork erkennt man an der Mod-Beschreibung und an den Log-Zeilen `Player Exclude: …`.

## Unterstützte Versionen

| | Version |
| --- | --- |
| Minecraft | 26.3 (Stonecutter-Target `26.3-fabric`) |
| Fabric API | AutoModpack braucht sie nicht. Die Login-Reihenfolge wurde gegen `fabric-networking-api-v1` 6.4.4 (Fabric API 0.169.0+26.3) geprüft |
| Java | 25 (Build und Server) |

Andere Targets aus dem Upstream-Repo enthalten den Code ebenfalls, geprüft ist aber nur 26.3.

## Installation

Auf dem **Server**: Das AutoModpack-Jar in `mods/` durch das Fork-Jar ersetzen. Clients behalten das Modrinth-AutoModpack `5.0.0-rc.7` (siehe Tabelle, Nachweis durch M1).

## Konfiguration

In `automodpack/server.conf` steht nach dem ersten Start mit dem Fork:

```hocon
# player UUIDs (with dashes) that never get the modpack: no sync, no download secret, no kick for a missing AutoModpack. Whitelist, bans and registry sync still apply. Example: player-exclude-uuids: ["069a79f4-44e9-4726-a5be-fca90e38aaf5"]
player-exclude-uuids: []
```

Beispiel mit zwei ausgeschlossenen Spielern (Namen nur als Kommentar, sie werden **nie** verglichen):

```hocon
# 069a79f4-44e9-4726-a5be-fca90e38aaf5 = Notch
# 853c80ef-3c37-49fd-aa49-938b674adae6 = jeb_
player-exclude-uuids: ["069a79f4-44e9-4726-a5be-fca90e38aaf5", "853c80ef-3c37-49fd-aa49-938b674adae6"]
```

**Namen gehören in Kommentarzeilen über dem Schlüssel.** rc.7 schreibt Listen beim Speichern neu (`ReconfConfigs.setArrays`, Upstream-Verhalten für alle Listen). Gespeichert wird bei jedem Start und jedem Reload. Kommentare **innerhalb** der Liste oder **hinter** ihr gehen dabei verloren, und eine mehrzeilige Liste wird zu einer Zeile. Die Einträge selbst bleiben erhalten, auch ungültige. Kommentarzeilen über dem Schlüssel bleiben stehen (`PlayerExcludeListTest.multiLineListValuesAndTheCommentLinesAboveTheKeySurviveASave`).

Regeln:

- **Nur UUIDs**, in der Schreibweise mit Bindestrichen. Groß-/Kleinschreibung und Leerzeichen am Rand sind egal. Anführungszeichen sind empfohlen.
- **Leere oder fehlende Liste** = Verhalten wie im Original. Eine ältere `server.conf` ohne den Schlüssel funktioniert weiter. Beim nächsten Start ergänzt AutoModpack den Schlüssel samt Kommentar (`Updated server.conf to the current config shape`). Alle übrigen Werte bleiben erhalten.
- **Ungültige Einträge** (Tippfehler, Namen, UUIDs ohne Bindestriche) brechen **nie** etwas ab. Sie werden beim Start und beim Reload als Warnung geloggt (`Player Exclude: ignoring invalid player-exclude-uuids entry '…'`) und ignoriert. Sie bleiben in der Liste stehen, bis du sie korrigierst.
- **Eine kaputte `server.conf`** (Syntaxfehler, zum Beispiel eine fehlende `]`) verhindert wie im Original den Start bzw. den Reload. Das ist Upstream-Verhalten und bleibt absichtlich so.
- **Änderungen übernehmen:** `/automodpack config reload` oder Neustart. Die neue Liste gilt ab dem nächsten Join. Download-Secrets frisch ausgeschlossener Spieler werden beim Reload sofort widerrufen.

### Zusammenspiel mit `require-modpack`

- `require-modpack: true` (Standard): Normale Spieler ohne AutoModpack werden wie gewohnt gekickt. Spieler auf der Liste werden **nicht** wegen fehlendem AutoModpack gekickt. Das ist die einzige gewollte Ausnahme und im Code kommentiert (`ModPackets.onReady`, `// Player Exclude: …`).
- `require-modpack: false`: Das Pack ist für alle optional. Spieler auf der Liste bekommen nicht einmal das Angebot.
- Spieler auf der Liste bekommen auch den Chat-Hinweis für Clients ohne AutoModpack (`nag-un-modded-clients`) nicht.

### Download-Host und Secrets

- Spieler auf der Liste bekommen beim Join **kein** Download-Secret.
- Secrets, die sie von früher noch haben, werden beim **Host-Start**, beim **Reload** und bei **jedem Join** widerrufen. Dafür ist `SecretsStore.removeHostSecret` aus Upstream `44b3ef06` wörtlich zurückportiert. Auch der Sync beim Spielstart wird dann vom Host abgelehnt, und der Client startet mit seinem lokalen Stand.
- Das gilt nur bei `validate-secrets: true` (Standard). Bei `false` liefert der Host an jeden aus. Der Fork warnt dann im Log, dass Spieler auf der Liste zwar keinen Sync beim Join bekommen, am Herunterladen aber nicht gehindert werden.
- Dateien aus `/automodpack host bootstrap install` enthalten ein Provisioning-Secret, das unabhängig von dieser Liste funktioniert. **Gib Spielern auf der Liste keine solche Datei.**

## UUID herausfinden – Online-Mode und Proxy

In die Liste gehört die UUID, die **AutoModpack beim Login sieht**. Bei normalen Accounts ist das die Mojang-UUID.

**Hinter Velocity mit FabricProxy-Lite ist das nur mit `hackEarlySend = true` gesichert.** Die Prüfung läuft beim ersten Login-Tick (`ServerLoginNetworkAddon.queryTick` → `ModPackets.onReady`), solange AutoModpacks Tick-Wrapper (`ServerLoginNetworkHandlerMixin`, Priorität 300) die Anmeldung im Zustand `VERIFYING` festhält. Vanilla 26.3 setzt das Profil nur in `ServerLoginPacketListenerImpl.startClientVerification`. FabricProxy-Lite setzt die weitergeleitete Mojang-UUID ohne `hackEarlySend` erst später, und AutoModpack sieht dann die Offline-UUID (`OfflinePlayer:<Name>`, UUID-Version 3). Der Fork erkennt diesen Fall: Ist die Liste nicht leer und kommt beim Login eine Version-3-UUID an, steht **einmal pro Serverstart** im Log:

```text
Player Exclude: the AutoModpack login sees an offline UUID (<uuid> for <name>), so Mojang UUIDs in player-exclude-uuids cannot match. Behind Velocity with FabricProxy-Lite set hackEarlySend = true in config/FabricProxy-Lite.toml. ...
```

So findest du die richtige UUID:

- `usercache.json` im Serververzeichnis (Name → UUID der Spieler, die schon einmal online waren),
- Dateinamen in `world/playerdata/<uuid>.dat`,
- [NameMC](https://namemc.com) oder die Mojang-API (Mojang-UUID per Name),
- für Spieler, die schon auf der Liste stehen: die Log-Zeile beim Join (siehe unten).

### Log beim Join eines ausgeschlossenen Spielers

```text
Player Exclude: skipping modpack sync for <Name> (<UUID>)
```

## Hinweise für Spieler auf der Liste

- **Deine Mods musst du selbst pflegen.** Du brauchst dieselben Mods in passenden Versionen wie der Server. Frag die Server-Admins nach der aktuellen Modliste.
- **Du hast AutoModpack installiert?** Kein Problem, du wirst beim Join nicht gekickt, und nichts wird heruntergeladen. Ein Modpack, das du **früher** von diesem Server geladen hast, bleibt in deiner Instanz aber aktiv. Zum Abschalten das Pack im Client deaktivieren bzw. entfernen oder eine Instanz ohne dieses Pack nutzen.

## Einschränkungen

- **Es gibt keinen vollständigen Mod-Abgleich.** Fabric prüft nicht allgemein auf „gleiche Mod-Liste, gleiche Versionen“. Sicher abgelehnt werden nur Clients, denen Registry-Einträge fehlen, also Blöcke, Items oder Biome (Fabric-Registry-Sync). Abweichende Mod-Versionen oder fehlende reine Logik- oder Client-Mods können zu Desyncs oder Fehlern im Spiel führen. Dafür ist der ausgeschlossene Spieler selbst verantwortlich.
- Hinter Velocity mit FabricProxy-Lite funktioniert der Ausschluss nur mit `hackEarlySend = true` (siehe oben).
- **AutoModpackVelocity 0.2.0-beta** liest und schreibt im `automodpack:data`-Paket die Felder `port`, `address` und `requiresMagic`. rc.7 nutzt `endpointHost` und `endpointPort`, und Gson ignoriert unbekannte Felder. Das Plugin ändert den Endpoint für rc.7 also nicht. Stelle `advertised-endpoint-host`/`-port` so ein, dass Clients den Host direkt erreichen.

## Bauen

Voraussetzung: JDK 25 (`JAVA_HOME`). Gradle lädt weitere Toolchains selbst herunter.

```bash
./gradlew :core:test
./gradlew build -x test -Pautomodpack.targets=26.3-fabric
```

Das installierbare Jar liegt danach unter `merged/automodpack-5.0.0-rc.7.jar`. Für die Auslieferung kannst du es in `automodpack-5.0.0-rc.7+player-exclude-rc7.1.jar` umbenennen. `stonecutter active` muss dafür nicht umgestellt werden.

**Windows mit Smart App Control bzw. WDAC:** Der Build entpackt die native Bibliothek `zstd-jni` nach `%TEMP%`, und die Anwendungssteuerung kann sie blockieren. Dann unter Linux, in WSL oder über GitHub Actions bauen.

## Eingriffe in Upstream-Dateien

Alle sind mit `// Player Exclude:` markiert und bewusst klein gehalten:

| Datei | Änderung |
| --- | --- |
| `core/.../auth/SecretsStore.java` | `removeByPlayer`/`removeHostSecret`, wörtlich aus Upstream `44b3ef06` |
| `core/.../config/ServerConfigJsons.java` | Feld `playerExcludeUuids` (`player-exclude-uuids`) |
| `src/.../networking/ModPackets.java` | Prüfung in `onReady`, vor der `HANDSHAKE`-Abfrage |
| `src/.../modpack/Commands.java` | Secrets beim Reload widerrufen |
| `core/.../protocol/netty/NettyServer.java` | Secrets beim Host-Start widerrufen |
| `core/src/test/.../auth/SecretsStoreTest.java` | Test für `removeByPlayer` |
| `gradle.properties`, `README.md` | Fork-Hinweis |

Neu sind `core/.../auth/PlayerExcludeList.java` und `core/src/test/.../auth/PlayerExcludeListTest.java`.

Bei einem späteren Rebase auf neuere Upstream-Stände ab `44b3ef06` fällt der Backport in `SecretsStore` weg, weil Upstream die Methode dann selbst hat. Ab `92c3e887` gibt es `ModPackets.onReady` nicht mehr, und die Prüfung gehört nach `ConnectS2CPacket.sendOnReady` (siehe Branch `feature/player-exclude`).

## Fehlersuche

| Problem | Ursache / Lösung |
| --- | --- |
| Spieler auf der Liste wird trotzdem synchronisiert | Steht `Player Exclude: skipping …` im Log? Wenn nicht: falsche UUID in der Liste, oder AutoModpack sieht hinter Velocity die Offline-UUID (Warnung im Log, `hackEarlySend = true` setzen). Reload vergessen? |
| Spieler auf der Liste wird gekickt | Ein Kick wegen AutoModpack kommt dann nicht vom Fork. Prüfe die Meldung: Whitelist, Bans oder Registry-Mismatch. |
| Warnung `ignoring invalid player-exclude-uuids entry` | Tippfehler oder Name statt UUID. Korrigieren und `/automodpack config reload`. |
| Server startet nach Änderung nicht | Syntaxfehler in `server.conf` (Upstream-Verhalten). Datei prüfen, zum Beispiel Klammern und Anführungszeichen in der Liste. |

## Lizenz

AutoModpack: Copyright (c) Skidamek und Mitwirkende, lizenziert unter der **GNU Lesser General Public License v3.0** (siehe [LICENSE](LICENSE)). Dieser Fork steht unter derselben Lizenz. Änderungen gegenüber dem Original: Funktion Player Exclude, siehe Tabelle „Eingriffe in Upstream-Dateien“ und die Commits `Player Exclude: …` auf `feature/player-exclude-rc7`.
