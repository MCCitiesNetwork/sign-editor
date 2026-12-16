# SignEditor

A Paper plugin that lets players change the text of signs that already exist, by command (`/sign`) or through
the game's sign editor, without breaking the sign. Built to the paper-plugin-playbook conventions.
The design is in `docs/superpowers/specs/`, the implementation plan in `docs/superpowers/plans/`.

## Build and test

```
./gradlew build            # compile, Checkstyle, JUnit, shaded jar in build/libs/
./gradlew test             # unit tests only
./gradlew runServer        # local Paper server with the plugin
```

- Java 25, Paper 26.3 only (`api-version: "26.3"`). No support for older versions. Folia is not supported.
- Single project. `buildSrc` holds `signeditor-conventions` (toolchain, Checkstyle, JUnit) and
  `signeditor-shared-relocation` (Shadow auto-relocation moves every bundled package under
  `com.minecraftcitiesnetwork.signeditor.libraries`; check the jar after adding a dependency).
- Every version is in `gradle/libs.versions.toml`; the project version only in `gradle.properties`.
- Group id `com.minecraftcitiesnetwork`. plugin-infrastructure comes from
  `https://maven.minecraftcitiesnetwork.com/snapshots`. It compiles against Configurate but does not bring it
  at run time, so `configurate-yaml` is declared explicitly.

```
TEST_TIMEOUT=90000 ./gradlew plugwrightTest   # live-server tests (needs Node.js); never part of build
./gradlew plugwrightTest -PtestFiles=editor   # one spec file
./gradlew plugwrightRunServerLocal            # the test server alone
```

## Release

- Repository: `MCCitiesNetwork/sign-editor`. `build.yml` builds every push and pull request.
- To release: set `version` in `gradle.properties` to the release version, commit, push, then publish a
  GitHub release whose tag is the bare version (`1.0.0`, no `v`). `release.yml` checks the tag against the
  version, builds, and attaches `signeditor-<version>.jar` to the release. The next commit opens the next
  snapshot.
- Nothing goes to a Maven repository: the plugin has no API for others to compile against.

## Layout

Packages under `com.minecraftcitiesnetwork.signeditor`:

| Package | Holds |
|---|---|
| (root) | `SignEditorPlugin` (server-side set-up, executors, shutdown), `SignEditorWiring` (builds every rule class over the seams; the plugin and `TestWiring` both use it), `Permissions` |
| `command` | `SignCommand` (Brigadier tree), `LineArguments` (the argument types), `LinesAndText` (splits `<lines> [text]`), `SignSuggestions` |
| `selection` | `LineSelection`, its parser, `LineSelectionError` (one case per error) and the exception that carries it |
| `text` | `SignTextFormat`: `&` codes to components and back; `LineLeaves`: a line taken apart into its stretches, each with its full style |
| `help` | `HelpPages` |
| `edit` | `SignAccess` (the seam to the world), `PaperSignAccess`, `SignEditService` (the edit pipeline, undo, redo, wax), `SignSide` (a position and a face), `SignLines` (whether lines are the same), `LinePatch` (some of a side's lines), `WaxSuspensions` (wax taken off for an editor session), value and result types |
| `history` | `SignHistory` |
| `clipboard` | `Clipboards` and its results |
| `waiting` | `Waiting` (a `PendingAction` or an `EditorSession`, itself `Open` or `Submitted`), `WaitingSlots`: the one thing a player has outstanding |
| `editor` | `EditorSessions`: the sign editor round trip |
| `target` | `SignTargeter`, `PaperSignTargeter`, `SignActions` (what each command does) |
| `listener` | Right-click, sign editor and quit listeners |
| `message` | `MessageKeys`, `MessageFiles`, `MessageReloader`, `SignReplies` |

## Rules

- Only `SignEditorPlugin`, `SignCommand`, `LineArguments`, `PaperSignAccess`, `PaperSignTargeter` and the
  listeners import server types (`org.bukkit`, `io.papermc`, `com.mojang`). Everything else takes seams and tests with fakes.
- A listener's `@EventHandler` reads plain values and passes them to a second method; tests call that one.
  `PendingClickListener` passes them straight to `SignActions.completePending`.
- Lines travel between classes as a `LinePatch`, never as a map. A player has one `Waiting` slot: starting
  anything new replaces it, and `WaitingSlots` cleans up a replaced editor session.
- A command edit leaves wax on; only an editor session takes it off, and puts it back when it ends. Wax goes
  off for a session through `WaitingSlots.takeWaxOff` only and back on when the session leaves its slot,
  unless a session on the same sign follows it
  (`WaitingSlots` drives `WaxSuspensions`); a suspended sign still counts as waxed.
- A sign side travels as a `SignSide`, never as a position and a face apart.
- Sign lines are compared with `SignLines.same`, never with `equals`: one line can be held as more than one
  component tree (the game's, the plugin's, another plugin's).
- A new rule class is built in `SignEditorWiring`. A test that needs more than one rule class takes them from
  `TestWiring`, so it runs the wiring that ships.
- A per-tick task (`SignActions.endOrphanedSessions`) ends sessions the game no longer takes a submission for.
  A session that leaves its slot, finished or abandoned, revokes the game's editor grant
  (`SignAccess.revokeEditor`), so a late submission is dropped. The one exception, as for wax: a session on the same sign
  follows it.
- No player-facing text in Java. A new message needs the key in `messages.yml` and the constant in
  `MessageKeys`; `MessageKeysTest` checks both directions.
- A new permission needs the constant in `Permissions` and the entry in `paper-plugin.yml`.
- Outcomes are sealed results; rule tests assert on the case, wording tests on the shipped `messages.yml`.
- The operator's `messages.yml` is never written after it is first created.

## Tests

- Unit (`./gradlew test`): every rule class, the listeners' logic methods, messages and reload.
- Live (`plugwrightTest`, 37 specs in `src/test/e2e/tests`): `SignCommand`, `LineArguments`, `PaperSignAccess`,
  `PaperSignTargeter`, the listeners and the plugin class, on a real server, including the sign editor.
- By hand only (the in-game table at the end of Task 17 in the plan): wax particles and sounds; wall,
  hanging and wall hanging signs; a newly placed sign; a player with one permission; a plugin that
  cancels the sign change event; reload with a broken file; a second player's right-click on a sign whose
  wax is off for another's session.

Live-test facts, each found the hard way:

- Bots join as 1.21.11 through ViaVersion and ViaBackwards. `src/test/e2e/plugins/bots-1-21-11.ts` also
  ends every bot tick (26.3 kicks a client that does not) and gives bots unique names.
- The `paperServerJar` task (`buildSrc`, `PaperServerJar`) puts the Paper build pinned in the catalog in place
  before plugwright provisions the server: plugwright alone downloads the oldest build of a version. The
  whitelist is turned off through plugwright's `writeFiles`.
- Bots never turn themselves: the server drops some looks a bot sends after a teleport. The helpers in
  `tests/support/signs.ts` have the server place and turn them (`tp` with a rotation).
- A test gets a second bot from the `createPlayer` fixture; `joinAtSign` stands it at the sign.
- A rejected command answers a bot too (a bad selection with the plugin's message, a command the player
  may not use with the game's "Unknown or incomplete command", or "Incorrect argument for command" when
  words follow `/sign`). Wait for that answer, then assert that
  nothing changed. A player with no permission gets no completion reply at all.
- Plugwright's tasks cannot use the configuration cache; they are marked so, and the rest of the build uses it.
- `acceptEula.set(true)` in the build records agreement to the Minecraft EULA.
- The test server runs EssentialsX with one sign type on (`enabledSigns`, written through `writeFiles`): with
  none on, it drops its sign handler and the editor specs cannot see it. It takes over `tp` (see `stand`).

## Decisions made in the plan

- P-1 `<lines> [text]` is one greedy string the plugin's argument types split; Brigadier's word argument stops at commas.
- P-2 The short form applies only when the first word starts with a digit; anything else is an unknown command.
- P-3 The sign-open listener runs at monitor priority and starts a session only for an uncancelled right-click.
  A second handler at lowest priority refuses a right-click on a sign whose wax is off for another's session.
- P-4 A colour code clears earlier styles.
- P-5 The format round trip is tested on the parser's flat form.
- P-6 The right-click listener ignores clicks another plugin cancelled; the action stays waiting.
- P-7 Wax bypass is read when the command runs and stored with the waiting action.
- P-8 (changed) After an editor submission, wax and the real sign are restored inside the monitor handler: the
  game checks wax before it raises the event.
- P-9 One background thread, for reading `messages.yml`, shut down on disable.
- P-10 `paper-api` is `compileOnly` and `testImplementation`.
- P-11 EssentialsX loads after SignEditor (`paper-plugin.yml`). Both read a sign change at LOWEST priority, and
  EssentialsX turns `&` codes into formatting there; run first, it makes every line of an editor submission
  differ from what was shown, so every line was written as plain text.
