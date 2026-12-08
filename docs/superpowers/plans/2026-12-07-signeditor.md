# SignEditor Implementation Plan

**Goal:** Build the SignEditor plugin for Paper 26.3 exactly as the design specifies, test-first, in 19 tasks.
**Spec:** `docs/superpowers/specs/2026-12-07-signeditor-design.md`

## How to read this plan

- The project is a single Gradle project, so test commands have no module prefix: `./gradlew test --tests "<class>"`.
- `--tests` reports success even when it matches nothing. After each run, check that the result file `build/test-results/test/TEST-<class>.xml` exists and shows the expected test count.
- Every task follows the same cycle: write the test, add a stub that compiles (methods throw `UnsupportedOperationException`), watch the test fail on an assertion or on that exception, implement, watch it pass, run `./gradlew build`, commit.
- Test listings leave out `package` and `import` lines. Add single explicit imports. Checkstyle rejects wildcard and static imports.
- Every reference-typed parameter and return type carries `@NotNull` or `@Nullable` (JetBrains). Listings show them on production signatures and leave them out of test bodies only where a line would wrap.
- The base package is `com.minecraftcitiesnetwork.signeditor`. Paths below are relative to `src/main/java/com/minecraftcitiesnetwork/signeditor/` (production) or `src/test/java/com/minecraftcitiesnetwork/signeditor/` (tests) unless they start at the project root.
- A line index is 0 to 3 in code. A line number is 1 to 4 in everything a player types or reads.
- Each task has a **Covers** line that lists the spec requirement IDs it delivers.

## Facts confirmed against the Paper 26.3 API jar

These were read from `paper-api-26.3.build.244-stable.jar` with `javap`. They settle spec limitation L-10.

| Need | API |
|---|---|
| Event before the editor opens | `io.papermc.paper.event.player.PlayerOpenSignEvent`: `getPlayer()`, `getSign()`, `getSide()`, `getCause()` (`PLACE`, `INTERACT`, `PLUGIN`, `UNKNOWN`), cancellable |
| Open the editor on a side | `HumanEntity.openSign(Sign, Side)` |
| Sign change event | `SignChangeEvent(Block, Player, List<Component>, Side)`, `lines()`, `line(int, Component)`, `getSide()` |
| Client-side preview | `Player.sendBlockUpdate(Location, TileState)` |
| Sign state | `Sign.getSide(Side)`, `SignSide.lines()`, `SignSide.line(int, Component)`, `Sign.isWaxed()`, `Sign.setWaxed(boolean)`, `Sign.getInteractableSideFor(Entity)` |
| Ray trace | `LivingEntity.rayTraceBlocks(double)` |
| Wax feedback | `Effect.COPPER_WAX_ON`, `Effect.COPPER_WAX_OFF`, `Sound.ITEM_AXE_WAX_OFF` |
| Syntax errors from components | `io.papermc.paper.command.brigadier.MessageComponentSerializer.message()` |
| Messages | `MessageContainer`: `load(ConfigurationNode)`, `messageFor(key, TagResolver...)`, `miniMessageFormattedFor(key)`, static `value(name, string)`, static `markup(name, component)` |

Two findings shape the tasks:

1. Brigadier's `StringArgumentType.word()` stops at a comma: it reads `1,3 foo` as `1`. The line selection therefore cannot be a `word` argument. See decision P-1.
2. The event has a `PLUGIN` cause, so `openSign` is expected to raise `PlayerOpenSignEvent` itself. The jar shows the constant but cannot show the behaviour, so this is an assumption. The design is safe either way: see decision P-3. Task 17 checks it by hand.

## Decisions made in this plan

The spec leaves these open. Each is the simplest choice that satisfies the spec.

| # | Decision | Reason |
|---|---|---|
| P-1 | Every `<lines>` argument reads a Brigadier greedy string that the plugin splits itself: the first word is the selection, the rest is the text. (As built: the split sits in custom argument types over that greedy string, see Amendments.) | `word()` rejects commas. The client still sees a standard greedy string, so nothing depends on how a client treats a custom argument type. Behaviour matches ARG-4 and ARG-5. |
| P-2 | The shorthand form applies only when the first word starts with a digit. Anything else gets the command system's unknown-command error. | ARG-7 needs unknown words to fail the normal way, not with a line selection error. |
| P-3 | The sign-open listener runs at monitor priority, not normal. It starts a session only for cause `INTERACT` (a right-click) that no plugin cancelled. Placing a new sign (`PLACE`) stays plain game behaviour. (As built: `SignAccess.openEditor` itself reports whether another plugin refused the opening, so the listener does nothing for cause `PLUGIN` and `EditorSessions` needs no guard, see Amendments.) | The listener must see the final cancel state, and it changes nothing in the event, so monitor is the correct priority. Spec section 9.1 names the right-click only. |
| P-4 | A colour code clears the styles set before it, as the game's own colour codes do. `&l&cX` is red and not bold; `&c&lX` is red and bold. | The spec does not say. Players who know `&` codes expect this. |
| P-5 | FMT-12 (round trip) is tested on the flat form the parser produces: a root with one child per run of equal style. A nested component converts to the same visible text, colours and styles. | Two components can look the same and differ in structure, so equality is only defined on one canonical form. |
| P-6 | The right-click listener ignores clicks that another plugin already cancelled. The pending action stays pending. | TGT-6 puts the listener last "so other plugins see the click first". Honouring their decision is the point of that order. |
| P-7 | Whether a player may bypass wax is read when the command runs and stored with the pending action. | TGT-10: permission is checked when the command is run, not at the click. |
| P-8 | After an editor submission, wax is put back and the real sign is re-sent on the next tick. (As built: both happen inside the monitor handler. See the amendments.) | The server writes the sign after the sign change event returns. Changing the sign inside the event would race with that write. |
| P-9 | The background executor is a single thread owned by the plugin class and shut down on disable. | THR-2 and THR-6. |
| P-10 | `paper-api` is `compileOnly` and `testImplementation`. | Tests compile against `Component`, so test-runtime alone (BUILD-8) is not enough. The sibling project does the same. |

## Types added to the spec's list (section 3.3)

| Type | Kind | Why |
|---|---|---|
| `edit.SignPosition` | Record `(UUID world, int x, int y, int z)` | ARCH-1 bars `Location` from the rule classes. |
| `edit.SignFace` | Enum `FRONT`, `BACK` | ARCH-1 bars Bukkit's `Side`. |
| `edit.EditRequest` | Record | One argument object for the pipeline. |
| `edit.HistoryResult`, `clipboard.CopyResult`, `clipboard.CutResult` | Sealed interfaces | PLAT-9: one case per outcome. |
| `selection.LineSelectionException` | Extends `IllegalArgumentException` | SEL-6: carries the error kind and its values. |
| `editor.EditorSessions`, `editor.OpenResult` | Class, sealed interface | Section 9 logic, apart from the store. |
| `target.SignTarget` | Record `(SignPosition, SignFace)` | What the targeter returns. |
| `target.SignActions` | Class | Runs or stores each action and sends the replies. |
| `target.PaperSignTargeter` | Class | The server implementation of `SignTargeter`. |
| `message.MessageFiles`, `message.MessageReloader`, `message.ReloadResult` | Classes, sealed interface | Section 16 loading and section 4.11. |
| `Permissions` | Final class of constants | One constant per node. |

Test-tree helpers: `TestFiles`, `TestLogs`, `FakeSignAccess`, `FakeSignTargeter`, `RecordingAudience`.

## Requirement map

| Spec area | Task |
|---|---|
| BUILD-1 to 10, PLAT-1, 2, 7, 11, section 14 declarations | 1 |
| MSG-0 to 5, 9 to 12, TEST-6 | 2 |
| SEL-1 to 6 | 3 |
| TAB-2, 3, 4, 7 and the filter of TAB-5 | 4 |
| FMT-1 to 13 | 5 |
| HELP-1 to 6, TAB-6 (page list) | 6 |
| PLAT-4, 6, HIST-1 to 3 | 7 |
| PIPE-1 to 11, WAX-10 to 14, the outcomes of section 8.2 | 8 |
| HIST-4 to 12 | 9 |
| WAX-1 to 8 | 10 |
| CLIP-1 to 8, 12, WAX-9 | 11 |
| EDIT-3 to 5, 7 to 13, ERR-2, TGT-4 (store) | 12 |
| OUT-1 to 3, the report of section 8.2, MSG-6 to 8 | 13 |
| TGT-3 to 5, 8 to 11, CLIP-9 to 11, CAN-1, 2, STA-1 to 3, SET-1 to 4, CLR-1, 2 | 14 |
| RLD-1 to 4, THR-2, 4, 5 | 15 |
| TGT-1, 2, SIDE-1 to 3, WAX-5, EDIT-6, PLAT-3 | 16 |
| CMD-1 to 6, ARG-1 to 8, TAB-1, 5, 6, PERM-1 to 3, VER-1, TGT-6, 7, EDIT-1, 2, ERR-1, 3, section 17, section 18, THR-1, 3, 6, 7, PLAT-5, 10, ARCH-1 to 3 | 17 |
| Live-server tests of the commands, real signs, targeting and the right-click | 18 |
| REL-1 to 10, BUILD-10 | 19 |
| PLAT-8, 9, TEST-1 to 5, CFG-1, 2 | Hold across all tasks: no settings file is created; rule classes name no server type; results are sealed. |

---

## Task 1: Scaffold, permissions and descriptor

**Covers:** BUILD-1 to BUILD-10, PLAT-1, PLAT-2, PLAT-7, PLAT-11, the 17 nodes of section 14.

**Files:**
- Create at the project root: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `buildSrc/settings.gradle.kts`, `buildSrc/build.gradle.kts`, `buildSrc/src/main/kotlin/signeditor-conventions.gradle.kts`, `buildSrc/src/main/kotlin/signeditor-shared-relocation.gradle.kts`, `config/checkstyle/checkstyle.xml`, `.editorconfig`, `.gitignore`, `CLAUDE.md`, `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`
- Create: `src/main/resources/paper-plugin.yml`, `SignEditorPlugin.java`, `Permissions.java`
- Test: `PluginDescriptorTest.java`, `TestFiles.java`

**Interfaces:**

```java
public final class Permissions {
    public static final String ALL = "signeditor.command.*";
    public static final String HELP = "signeditor.command.help";
    public static final String UI = "signeditor.command.ui";
    public static final String SET = "signeditor.command.set";
    public static final String CLEAR = "signeditor.command.clear";
    public static final String CANCEL = "signeditor.command.cancel";
    public static final String STATUS = "signeditor.command.status";
    public static final String COPY = "signeditor.command.copy";
    public static final String CUT = "signeditor.command.cut";
    public static final String PASTE = "signeditor.command.paste";
    public static final String UNDO = "signeditor.command.undo";
    public static final String REDO = "signeditor.command.redo";
    public static final String WAX = "signeditor.command.wax";
    public static final String WAX_BYPASS = "signeditor.command.wax.bypass";
    public static final String UNWAX = "signeditor.command.unwax";
    public static final String VERSION = "signeditor.command.version";
    public static final String RELOAD = "signeditor.command.reload";
}

// Test tree
public final class TestFiles {
    public static byte @NotNull [] bundled(@NotNull String fileName);              // from the classpath
    public static @NotNull ConfigurationNode bundledNode(@NotNull String fileName); // parsed as YAML
}
```

Steps:

- [ ] Run `git init` and create `.gitignore` with: `.gradle/`, `build/`, `!gradle/wrapper/gradle-wrapper.jar`, `.idea/`, `*.iml`, `.vscode/`, `.DS_Store`, `*.log`, `hs_err_pid*`, `replay_pid*`, `run/`.
- [ ] Copy the Gradle 9.8.2 wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/`) from the sibling project `../PetMaster`.
- [ ] Write `gradle.properties`: `version=1.0.0-SNAPSHOT`.
- [ ] Write `settings.gradle.kts`: `rootProject.name = "signeditor"`.
- [ ] Write `gradle/libs.versions.toml`:

```toml
[versions]
java = "25"
minecraft = "26.3"
paper-api = "26.3.build.244-stable"
annotations = "26.1.0"
plugin-infrastructure = "1.0.0-SNAPSHOT"
configurate = "4.2.0"
junit = "6.1.3"
checkstyle = "14.4.0"
shadow = "9.6.1"
run-paper = "3.1.0"

[libraries]
paper-api = { module = "io.papermc.paper:paper-api", version.ref = "paper-api" }
annotations = { module = "org.jetbrains:annotations", version.ref = "annotations" }
plugin-infrastructure = { module = "com.minecraftcitiesnetwork:plugin-infrastructure", version.ref = "plugin-infrastructure" }
configurate-yaml = { module = "org.spongepowered:configurate-yaml", version.ref = "configurate" }
junit-bom = { module = "org.junit:junit-bom", version.ref = "junit" }
junit-jupiter = { module = "org.junit.jupiter:junit-jupiter" }
junit-platform-launcher = { module = "org.junit.platform:junit-platform-launcher" }
shadow-gradle-plugin = { module = "com.gradleup.shadow:shadow-gradle-plugin", version.ref = "shadow" }

[plugins]
run-paper = { id = "xyz.jpenilla.run-paper", version.ref = "run-paper" }
```

- [ ] Write `buildSrc/settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
```

- [ ] Write `buildSrc/build.gradle.kts`:

```kotlin
plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    // Puts Shadow on every build script's classpath, so the project applies it without a version.
    implementation(libs.shadow.gradle.plugin)
}
```

- [ ] Write `buildSrc/src/main/kotlin/signeditor-conventions.gradle.kts`:

```kotlin
plugins {
    java
    checkstyle
}

// Precompiled script plugins cannot use the generated `libs` accessors, so the catalog is read by name.
val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

group = "com.minecraftcitiesnetwork"
version = providers.gradleProperty("version").get()

val targetJavaVersion = libs.findVersion("java").get().requiredVersion.toInt()

java.toolchain.languageVersion.set(JavaLanguageVersion.of(targetJavaVersion))

repositories {
    mavenCentral()
    maven {
        name = "papermc-repo"
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
    maven {
        name = "minecraftcitiesnetwork-snapshots"
        url = uri("https://maven.minecraftcitiesnetwork.com/snapshots")
        mavenContent { snapshotsOnly() }
    }
    maven {
        name = "minecraftcitiesnetwork-releases"
        url = uri("https://maven.minecraftcitiesnetwork.com/releases")
        mavenContent { releasesOnly() }
    }
}

dependencies {
    compileOnly(libs.findLibrary("annotations").get())
    testCompileOnly(libs.findLibrary("annotations").get())
    testImplementation(platform(libs.findLibrary("junit-bom").get()))
    testImplementation(libs.findLibrary("junit-jupiter").get())
    testRuntimeOnly(libs.findLibrary("junit-platform-launcher").get())
}

checkstyle {
    toolVersion = libs.findVersion("checkstyle").get().requiredVersion
    configDirectory.set(rootProject.layout.projectDirectory.dir("config/checkstyle"))
}

tasks {
    test {
        useJUnitPlatform()
    }

    withType(JavaCompile::class) {
        options.release.set(targetJavaVersion)
        options.encoding = "UTF-8"
        options.isFork = true
        options.isDeprecation = true
    }
}
```

- [ ] Write `buildSrc/src/main/kotlin/signeditor-shared-relocation.gradle.kts`:

```kotlin
plugins {
    id("com.gradleup.shadow")
}

// Every bundled package, transitive ones included, moves under one prefix, so another plugin that
// ships a different version of the same library cannot clash.
tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    enableAutoRelocation = true
    relocationPrefix = "com.minecraftcitiesnetwork.signeditor.libraries"
}
```

- [ ] Write `build.gradle.kts`:

```kotlin
plugins {
    java
    id("signeditor-conventions")
    id("com.gradleup.shadow")
    id("signeditor-shared-relocation")
    alias(libs.plugins.run.paper)
}

dependencies {
    compileOnly(libs.paper.api)
    implementation(libs.plugin.infrastructure)
    // plugin-infrastructure compiles against Configurate but does not bring it at run time.
    implementation(libs.configurate.yaml)
    // compileOnly is not on the test classpath; tests compile against Adventure types.
    testImplementation(libs.paper.api)
}

tasks {
    build {
        dependsOn(shadowJar)
    }

    // The shaded jar takes the plain name, so the thin jar moves out of the way.
    jar {
        archiveClassifier = "unshaded"
    }

    shadowJar {
        archiveBaseName = "signeditor"
        archiveClassifier = ""
        mergeServiceFiles()
    }

    processResources {
        val projectVersion = version
        // Declared as an input so a version change re-expands the descriptor.
        inputs.property("version", projectVersion)
        filesMatching("paper-plugin.yml") {
            expand("version" to projectVersion)
        }
    }

    runServer {
        minecraftVersion(libs.versions.minecraft.get())
    }
}
```

- [ ] Copy the playbook's `checkstyle.xml` to `config/checkstyle/checkstyle.xml` and its `editorconfig.txt` to `.editorconfig` (both under the playbook's `skills/project-setup/references/`).
- [ ] Write the failing test `PluginDescriptorTest.java` and the helper `TestFiles.java`:

```java
/** The files shipped in the jar, read from the test classpath. */
public final class TestFiles {

    private TestFiles() {
    }

    public static byte @NotNull [] bundled(@NotNull String fileName) {
        try (InputStream stream = TestFiles.class.getResourceAsStream("/" + fileName)) {
            Assertions.assertNotNull(stream, fileName + " is not on the classpath");
            return stream.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static @NotNull ConfigurationNode bundledNode(@NotNull String fileName) {
        try {
            return YamlConfigurationLoader.builder()
                    .buildAndLoadString(new String(bundled(fileName), StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
```

```java
class PluginDescriptorTest {

    private static final ConfigurationNode DESCRIPTOR = TestFiles.bundledNode("paper-plugin.yml");

    @Test
    void everyPermissionConstantIsDeclaredWithADescriptionAndDefaultsToOp() throws IllegalAccessException {
        for (String node : declaredConstants()) {
            ConfigurationNode declared = DESCRIPTOR.node("permissions", node);
            Assertions.assertFalse(declared.virtual(), node + " is not declared in paper-plugin.yml");
            Assertions.assertFalse(declared.node("description").getString("").isBlank(), node + " has no description");
            Assertions.assertEquals("op", declared.node("default").getString(), node + " must default to op");
        }
    }

    @Test
    void everyDeclaredPermissionHasAConstant() throws IllegalAccessException {
        Set<String> constants = new HashSet<>(declaredConstants());
        for (Object node : DESCRIPTOR.node("permissions").childrenMap().keySet()) {
            Assertions.assertTrue(constants.contains(String.valueOf(node)), node + " has no constant in Permissions");
        }
    }

    @Test
    void thereAreSeventeenNodes() throws IllegalAccessException {
        Assertions.assertEquals(17, declaredConstants().size());
    }

    @Test
    void theWildcardGrantsEveryOtherNode() throws IllegalAccessException {
        Set<String> children = new HashSet<>();
        for (Object child : DESCRIPTOR.node("permissions", Permissions.ALL, "children").childrenMap().keySet()) {
            children.add(String.valueOf(child));
        }
        Set<String> others = new HashSet<>(declaredConstants());
        others.remove(Permissions.ALL);
        Assertions.assertEquals(others, children);
    }

    @Test
    void theDescriptorTargetsPaper263AndDeclaresNoCommandsOrFoliaSupport() {
        Assertions.assertEquals("26.3", DESCRIPTOR.node("api-version").getString());
        Assertions.assertEquals("SignEditor", DESCRIPTOR.node("name").getString());
        Assertions.assertTrue(DESCRIPTOR.node("commands").virtual());
        Assertions.assertTrue(DESCRIPTOR.node("folia-supported").virtual());
    }

    private static List<String> declaredConstants() throws IllegalAccessException {
        List<String> nodes = new ArrayList<>();
        for (Field field : Permissions.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                nodes.add((String) field.get(null));
            }
        }
        return nodes;
    }
}
```

- [ ] Add the stub: `Permissions` with only `ALL`, and a `paper-plugin.yml` holding only `name`, `version`, `main` and `api-version`. Add `SignEditorPlugin extends JavaPlugin` with an empty body.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.PluginDescriptorTest"` and expect FAIL: `thereAreSeventeenNodes` reports 1, and the wildcard has no children.
- [ ] Implement: the 17 constants above, and the full `paper-plugin.yml`:

```yaml
name: SignEditor
version: "${version}"
main: com.minecraftcitiesnetwork.signeditor.SignEditorPlugin
api-version: "26.3"
description: Edit the text of existing signs by command or through the sign editor.

# Every permission is declared here with a description and a default.
permissions:
  signeditor.command.*:
    description: Every SignEditor permission.
    default: op
    children:
      signeditor.command.help: true
      signeditor.command.ui: true
      signeditor.command.set: true
      signeditor.command.clear: true
      signeditor.command.cancel: true
      signeditor.command.status: true
      signeditor.command.copy: true
      signeditor.command.cut: true
      signeditor.command.paste: true
      signeditor.command.undo: true
      signeditor.command.redo: true
      signeditor.command.wax: true
      signeditor.command.wax.bypass: true
      signeditor.command.unwax: true
      signeditor.command.version: true
      signeditor.command.reload: true
  signeditor.command.help:
    description: List the sign commands you may use with /sign help.
    default: op
  signeditor.command.ui:
    description: Open the sign editor with /sign ui, and get formatting codes, history and feedback when you right-click a sign to edit it.
    default: op
  signeditor.command.set:
    description: Set sign lines with /sign set and its short form.
    default: op
  signeditor.command.clear:
    description: Blank sign lines with /sign clear and its short form.
    default: op
  signeditor.command.cancel:
    description: Cancel a waiting sign action with /sign cancel.
    default: op
  signeditor.command.status:
    description: Show your history, waiting action and clipboard with /sign status.
    default: op
  signeditor.command.copy:
    description: Copy sign lines with /sign copy.
    default: op
  signeditor.command.cut:
    description: Cut sign lines with /sign cut.
    default: op
  signeditor.command.paste:
    description: Paste copied lines onto a sign with /sign paste.
    default: op
  signeditor.command.undo:
    description: Undo your latest sign edit with /sign undo.
    default: op
  signeditor.command.redo:
    description: Redo your latest undone sign edit with /sign redo.
    default: op
  signeditor.command.wax:
    description: Wax a sign with /sign wax.
    default: op
  signeditor.command.wax.bypass:
    description: Edit the text of waxed signs. The wax is put back after the edit.
    default: op
  signeditor.command.unwax:
    description: Remove the wax from a sign with /sign unwax.
    default: op
  signeditor.command.version:
    description: Show the installed SignEditor version with /sign version.
    default: op
  signeditor.command.reload:
    description: Reload messages.yml with /sign reload.
    default: op
```

- [ ] Run the same command and expect PASS, 5 tests.
- [ ] Write the starter `CLAUDE.md`: one paragraph on what the plugin does; the commands `./gradlew build`, `./gradlew test`, `./gradlew runServer`; "Java 25, Paper 26.3 only"; the two `buildSrc` conventions; where versions live. Task 19 completes it.
- [ ] Run `./gradlew build` and expect `BUILD SUCCESSFUL` with `checkstyleMain`, `checkstyleTest` and `test` executed. A `compileKotlin` JVM-target warning from `buildSrc` is expected and harmless.
- [ ] Check the jar: `unzip -l build/libs/signeditor-1.0.0-SNAPSHOT.jar | grep -c "com/minecraftcitiesnetwork/signeditor/libraries/"` prints a number above 0, and `unzip -l build/libs/signeditor-1.0.0-SNAPSHOT.jar | grep -E "^.* (org/spongepowered|com/minecraftcitiesnetwork/pluginInfrastructure)/"` prints nothing.
- [ ] Commit: `chore: scaffold the SignEditor build, descriptor and permissions`.

---

## Task 2: Messages

**Covers:** MSG-0 to MSG-5, MSG-9 to MSG-12, TEST-6.

**Files:**
- Create: `src/main/resources/messages.yml`, `message/MessageKeys.java`, `message/MessageFiles.java`
- Modify: `TestFiles.java` (add the two methods below)
- Test: `message/MessageKeysTest.java`, `message/MessageFilesTest.java`

**Interfaces:**

```java
public final class MessageKeys {   // 61 constants; "prefix" has none because code never asks for it
    public static final String COMMON_PLAYERS_ONLY = "common.players-only";
    public static final String COMMON_ERROR = "common.error";
    public static final String HELP_HEADER = "help.header";
    public static final String HELP_HEADER_SINGLE = "help.header-single";
    public static final String HELP_USAGE_HELP = "help.usage.help";        // and UI, SET, CLEAR, CANCEL, STATUS, COPY,
                                                                           // CUT, PASTE, UNDO, REDO, WAX, UNWAX, VERSION, RELOAD
    public static final String TARGET_RIGHT_CLICK_SIGN = "target.right-click-sign";
    public static final String PENDING_CANCELLED = "pending.cancelled";
    public static final String PENDING_NONE_TO_CANCEL = "pending.none-to-cancel";
    public static final String EDIT_UNCHANGED = "edit.unchanged";          // and FORBIDDEN, SIGN_GONE, EDITOR_FAILED, BEFORE_HEADER,
                                                                           // AFTER_HEADER, AFTER_HEADER_MODIFIED, LINE,
                                                                           // LINE_CHANGED_BEFORE, LINE_CHANGED_AFTER, LINE_UNSET
    public static final String SELECTION_NOT_A_NUMBER = "selection.not-a-number";   // and OUT_OF_RANGE, REVERSED_RANGE, MALFORMED_RANGE
    public static final String CLIPBOARD_COPIED_HEADER = "clipboard.copied-header"; // and CUT_HEADER, EMPTY
    public static final String HISTORY_NOTHING_TO_UNDO = "history.nothing-to-undo"; // and NOTHING_TO_REDO
    public static final String WAX_APPLIED = "wax.applied";                // and REMOVED, FORBIDDEN_WAXED
    public static final String STATUS_HISTORY = "status.history";          // and PENDING, PENDING_NONE, PENDING_HINT,
                                                                           // CLIPBOARD_HEADER, CLIPBOARD_EMPTY
    public static final String ACTION_COPY = "action.copy";                // and CUT, PASTE, CHANGE_TEXT, OPEN_EDITOR, WAX, UNWAX
    public static final String VERSION_INFO = "version.info";
    public static final String RELOAD_SUCCESS = "reload.success";
    public static final String RELOAD_FAILED = "reload.failed";
}
```

Each constant name is its key in upper snake case with the dot and hyphens as underscores. Write all 61 out.

```java
public final class MessageFiles {
    public static final String FILE_NAME = "messages.yml";

    /** Parses YAML held in memory. */
    public static @NotNull ConfigurationNode parse(byte @NotNull [] yaml) throws IOException;

    /**
     * Writes defaults/messages.yml on every call, writes messages.yml only when absent, then returns the
     * operator's file with the bundled file filling the keys it lacks. Never writes to an existing messages.yml.
     */
    public static @NotNull ConfigurationNode load(@NotNull Path dataFolder, byte @NotNull [] bundled) throws IOException;

    /** Every dotted leaf key of a node, sorted. */
    public static @NotNull List<String> keys(@NotNull ConfigurationNode root);
}

// TestFiles additions
public static @NotNull MessageContainer shippedMessages();      // the bundled messages.yml, loaded as the plugin loads it
public static @NotNull List<String> shippedMessageKeys();       // MessageFiles.keys(...) without "prefix"
```

Steps:

- [ ] Write the failing tests:

```java
class MessageKeysTest {

    @Test
    void everyDeclaredKeyIsPresentInTheShippedFile() throws IllegalAccessException {
        MessageContainer messages = TestFiles.shippedMessages();
        for (String key : declaredKeys()) {
            Assertions.assertNotEquals(key, messages.miniMessageFormattedFor(key),
                    "MessageKeys declares '" + key + "' but messages.yml has no such key");
        }
    }

    @Test
    void everyShippedKeyHasADeclaredConstant() throws IllegalAccessException {
        Set<String> declared = new HashSet<>(declaredKeys());
        for (String key : TestFiles.shippedMessageKeys()) {
            Assertions.assertTrue(declared.contains(key),
                    "messages.yml defines '" + key + "' but MessageKeys has no constant for it");
        }
    }

    @Test
    void theShippedFileHasSixtyOneKeysAndAPrefix() throws IllegalAccessException {
        Assertions.assertEquals(61, declaredKeys().size());
        Assertions.assertEquals(61, TestFiles.shippedMessageKeys().size());
        Assertions.assertNotEquals("prefix", TestFiles.shippedMessages().miniMessageFormattedFor("prefix"));
    }

    private static List<String> declaredKeys() throws IllegalAccessException {
        List<String> keys = new ArrayList<>();
        for (Field field : MessageKeys.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                keys.add((String) field.get(null));
            }
        }
        Assertions.assertFalse(keys.isEmpty(), "reflection found no keys; the walk is broken");
        return keys;
    }
}
```

```java
class MessageFilesTest {

    @TempDir
    Path dataFolder;

    private static final byte[] BUNDLED = TestFiles.bundled(MessageFiles.FILE_NAME);

    @Test
    void theFirstLoadWritesTheLiveFileAndTheReferenceCopy() throws IOException {
        MessageFiles.load(this.dataFolder, BUNDLED);

        Assertions.assertArrayEquals(BUNDLED, Files.readAllBytes(this.dataFolder.resolve("messages.yml")));
        Assertions.assertArrayEquals(BUNDLED, Files.readAllBytes(this.dataFolder.resolve("defaults/messages.yml")));
    }

    @Test
    void anOperatorsWordingWinsAndAKeyTheyOmitUsesTheShippedWording() throws IOException {
        Files.writeString(this.dataFolder.resolve("messages.yml"), "edit:\n  unchanged: '<red>Nope</red>'\n");
        MessageContainer messages = new MessageContainer();

        messages.load(MessageFiles.load(this.dataFolder, BUNDLED));

        Assertions.assertEquals("<red>Nope</red>", messages.miniMessageFormattedFor(MessageKeys.EDIT_UNCHANGED));
        Assertions.assertEquals(TestFiles.shippedMessages().miniMessageFormattedFor(MessageKeys.EDIT_FORBIDDEN),
                messages.miniMessageFormattedFor(MessageKeys.EDIT_FORBIDDEN));
    }

    @Test
    void anExistingOperatorFileIsNeverRewritten() throws IOException {
        String theirs = "# my notes\nedit:\n  unchanged: '<red>Nope</red>'\n";
        Files.writeString(this.dataFolder.resolve("messages.yml"), theirs);

        MessageFiles.load(this.dataFolder, BUNDLED);

        Assertions.assertEquals(theirs, Files.readString(this.dataFolder.resolve("messages.yml")));
    }

    @Test
    void aBrokenOperatorFileFailsTheLoad() throws IOException {
        Files.writeString(this.dataFolder.resolve("messages.yml"), "edit: [unclosed\n");

        Assertions.assertThrows(IOException.class, () -> MessageFiles.load(this.dataFolder, BUNDLED));
    }

    @Test
    void keysListsEveryDottedLeaf() throws IOException {
        List<String> keys = MessageFiles.keys(MessageFiles.parse("a:\n  b: x\n  c:\n    d: y\ne: z\n".getBytes(StandardCharsets.UTF_8)));

        Assertions.assertEquals(List.of("a.b", "a.c.d", "e"), keys);
    }
}
```

- [ ] Add stubs: `MessageKeys` with only `EDIT_UNCHANGED` and `EDIT_FORBIDDEN`; `MessageFiles` methods throwing `UnsupportedOperationException`; a `messages.yml` holding only `prefix`; the two `TestFiles` methods implemented as specified.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.message.*"` and expect FAIL: the key counts are wrong and `MessageFiles` throws.
- [ ] Implement `MessageFiles`:
  - `parse`: `YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).buildAndLoadString(new String(yaml, StandardCharsets.UTF_8))`.
  - `load`: create `defaults/`; write `bundled` to `defaults/messages.yml`; write it to `messages.yml` only if `Files.notExists`; load the live file with the same loader settings and `.path(live)`; call `operator.mergeFrom(parse(bundled))` (the operator's node is the receiver, so their wording wins); return `operator`.
  - `keys`: walk the node; a node that is not a map is a leaf, and its key is its path elements joined with `.`; sort the result.
- [ ] Implement all 61 `MessageKeys` constants and the full `messages.yml`:

```yaml
# SignEditor messages, in MiniMessage format: docs.advntr.dev/minimessage
# Keys you leave out use the wording in defaults/messages.yml.
#
# Colours:  <green> something happened   <red> something did not   <yellow> a state you are in
#           <gold> the thing acted on    <white> a live value or a command to type
#           <gray> a hint                <dark_gray> structure only
# <prefix> goes on lines that stand alone. Rows inside a listing do not carry it.
# The comment above a key, or above its group, lists the placeholders it takes.

# No placeholders.
prefix: '<dark_gray>[<gold>Sign</gold>]</dark_gray>'

# No placeholders.
common:
  players-only: '<prefix> <red>Only players can use this command.</red>'
  error: '<prefix> <red>Something went wrong.</red> <gray>The server log has the details.</gray>'

help:
  # <page> <pages>
  header: '<prefix> <gold>Sign commands</gold> <dark_gray>(page <white><page></white> of <white><pages></white>)</dark_gray>'
  # No placeholders.
  header-single: '<prefix> <gold>Sign commands</gold>'
  # No placeholders. One row per command; a player only sees the rows for commands they may use.
  usage:
    help: '<white>/sign help [page]</white> <dark_gray>-</dark_gray> <gray>List the commands you can use.</gray>'
    ui: '<white>/sign ui</white> <dark_gray>-</dark_gray> <gray>Open the sign editor on a sign.</gray>'
    set: '<white>/sign [set] \<lines> [text]</white> <dark_gray>-</dark_gray> <gray>Set lines, such as 1 or 1,3 or 2-4, to the text.</gray>'
    clear: '<white>/sign [clear] [lines]</white> <dark_gray>-</dark_gray> <gray>Blank the lines, or the whole sign.</gray>'
    cancel: '<white>/sign cancel</white> <dark_gray>-</dark_gray> <gray>Cancel the action that waits for a right-click.</gray>'
    status: '<white>/sign status</white> <dark_gray>-</dark_gray> <gray>Show your history, waiting action and clipboard.</gray>'
    copy: '<white>/sign copy [lines]</white> <dark_gray>-</dark_gray> <gray>Copy lines to your clipboard.</gray>'
    cut: '<white>/sign cut [lines]</white> <dark_gray>-</dark_gray> <gray>Copy lines, then blank them on the sign.</gray>'
    paste: '<white>/sign paste</white> <dark_gray>-</dark_gray> <gray>Write your clipboard onto a sign.</gray>'
    undo: '<white>/sign undo</white> <dark_gray>-</dark_gray> <gray>Revert your latest sign edit.</gray>'
    redo: '<white>/sign redo</white> <dark_gray>-</dark_gray> <gray>Reapply the edit you last undid.</gray>'
    wax: '<white>/sign wax</white> <dark_gray>-</dark_gray> <gray>Wax a sign.</gray>'
    unwax: '<white>/sign unwax</white> <dark_gray>-</dark_gray> <gray>Remove the wax from a sign.</gray>'
    version: '<white>/sign version</white> <dark_gray>-</dark_gray> <gray>Show the installed version.</gray>'
    reload: '<white>/sign reload</white> <dark_gray>-</dark_gray> <gray>Reload messages.yml.</gray>'

# No placeholders.
target:
  right-click-sign: '<prefix> <yellow>Right-click a sign to apply this.</yellow> <gray>Use <white>/sign cancel</white> to stop.</gray>'

# No placeholders.
pending:
  cancelled: '<prefix> <green>Cancelled the waiting action.</green>'
  none-to-cancel: '<prefix> <red>You have nothing to cancel.</red>'

edit:
  # No placeholders.
  unchanged: '<prefix> <red>The sign did not change.</red>'
  forbidden: '<prefix> <red>You may not edit that sign.</red> <gray>Another plugin refused the edit.</gray>'
  sign-gone: '<prefix> <red>That sign no longer exists.</red>'
  editor-failed: '<prefix> <red>The sign editor could not be opened.</red>'
  before-header: '<prefix> <gold>Before:</gold>'
  after-header: '<prefix> <gold>After:</gold>'
  after-header-modified: '<prefix> <gold>After</gold> <gray>(another plugin changed the result)</gray><gold>:</gold>'
  # <number> <text>
  line: '<dark_gray> <number>:</dark_gray> <reset><text>'
  # <number> <text>
  line-changed-before: '<red> <number>:</red> <reset><text>'
  # <number> <text>
  line-changed-after: '<green> <number>:</green> <reset><text>'
  # <number>
  line-unset: '<dark_gray> <number>: <i>not copied</i></dark_gray>'

# Shown as command syntax errors, so they carry no prefix.
selection:
  # <input>
  not-a-number: "'<input>' is not a line number. Use numbers such as 1 or 1,3 or 2-4."
  # <min> <max> <input>
  out-of-range: 'Line numbers go from <min> to <max>, but you typed <input>.'
  # <low> <high>
  reversed-range: 'The range <low>-<high> runs backwards. Put the lower number first.'
  # <input>
  malformed-range: "'<input>' is not a range. A range has one hyphen, such as 2-4."

# No placeholders.
clipboard:
  copied-header: '<prefix> <green>Lines copied:</green>'
  cut-header: '<prefix> <green>Lines cut:</green>'
  empty: '<prefix> <red>Your clipboard is empty.</red> <gray>Use <white>/sign copy</white> first.</gray>'

# No placeholders.
history:
  nothing-to-undo: '<prefix> <red>You have nothing to undo.</red>'
  nothing-to-redo: '<prefix> <red>You have nothing to redo.</red>'

# No placeholders.
wax:
  applied: '<prefix> <green>Wax applied.</green>'
  removed: '<prefix> <green>Wax removed.</green>'
  forbidden-waxed: '<prefix> <red>You may not edit the text of waxed signs.</red>'

status:
  # <undos> <redos>
  history: '<prefix> <gold>History:</gold> <gray>undo available <white><undos></white>, redo available <white><redos></white></gray>'
  # <action>
  pending: '<prefix> <gold>Waiting action:</gold> <yellow><action></yellow>'
  # No placeholders.
  pending-none: '<prefix> <gold>Waiting action:</gold> <gray>none</gray>'
  pending-hint: '<gray> Right-click a sign to apply it.</gray>'
  clipboard-header: '<prefix> <gold>Clipboard:</gold>'
  clipboard-empty: '<prefix> <gold>Clipboard:</gold> <gray>empty</gray>'

# No placeholders. The names of waiting actions, shown by /sign status.
action:
  copy: 'copy sign text'
  cut: 'cut sign text'
  paste: 'paste lines from clipboard'
  change-text: 'change sign text'
  open-editor: 'open sign editor'
  wax: 'apply wax to sign'
  unwax: 'remove wax from sign'

version:
  # <version>
  info: '<prefix> <gray>SignEditor version <white><version></white></gray>'

# No placeholders.
reload:
  success: '<prefix> <green>Messages reloaded.</green>'
  failed: '<prefix> <red>The reload failed, so the previous messages are still in use.</red> <gray>The server log has the details.</gray>'
```

- [ ] Run the same command and expect PASS, 8 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: add the message file, its keys and its loader`.

---

## Task 3: Line selection

**Covers:** SEL-1 to SEL-6.

**Files:**
- Create: `selection/LineSelection.java`, `selection/LineSelectionParser.java`, `selection/LineSelectionException.java`
- Test: `selection/LineSelectionParserTest.java`

**Interfaces:**

```java
/** Line numbers 1 to 4, ascending. */
public record LineSelection(@NotNull SortedSet<Integer> lines) {
    public static final int MIN = 1;
    public static final int MAX = 4;
    public LineSelection { lines = Collections.unmodifiableSortedSet(new TreeSet<>(lines)); }
    public static @NotNull LineSelection all();            // 1, 2, 3, 4
    public boolean contains(int lineNumber);
    public boolean coversEveryLine();
}

public final class LineSelectionException extends IllegalArgumentException {
    public enum Kind { NOT_A_NUMBER, OUT_OF_RANGE, REVERSED_RANGE, MALFORMED_RANGE }
    public @NotNull Kind kind();
    public @NotNull String input();   // the offending text: a bound, a number or an item
    public int low();                 // REVERSED_RANGE only, otherwise 0
    public int high();                // REVERSED_RANGE only, otherwise 0
}

public final class LineSelectionParser {
    /** @throws LineSelectionException for every invalid input; nothing else is thrown */
    public static @NotNull LineSelection parse(@NotNull String input);
}
```

Steps:

- [ ] Write the failing test:

```java
class LineSelectionParserTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1|1", "1-1|1", "1,3|1 3", "1-3|1 2 3", "1-2,4|1 2 4", "2-3,1,4|1 2 3 4", "2,2,2,3,3|2 3", "1-3,2-4|1 2 3 4"})
    void aValidSelectionGivesItsLinesInAscendingOrder(String input, String expected) {
        List<Integer> lines = Arrays.stream(expected.split(" ")).map(Integer::valueOf).toList();

        Assertions.assertEquals(lines, List.copyOf(LineSelectionParser.parse(input).lines()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "1-a", "1,,3", ",1", "1,", "1-", "", "1 2", "١"})
    void textThatIsNotANumberIsRejected(String input) {
        Assertions.assertEquals(LineSelectionException.Kind.NOT_A_NUMBER, kindOf(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "5", "0-4", "-1", "1-5", "99999999999999999999"})
    void aNumberOutsideOneToFourIsRejected(String input) {
        Assertions.assertEquals(LineSelectionException.Kind.OUT_OF_RANGE, kindOf(input));
    }

    @Test
    void aRangeThatRunsBackwardsIsRejectedWithItsBounds() {
        LineSelectionException error = Assertions.assertThrows(LineSelectionException.class,
                () -> LineSelectionParser.parse("3-1"));

        Assertions.assertEquals(LineSelectionException.Kind.REVERSED_RANGE, error.kind());
        Assertions.assertEquals(3, error.low());
        Assertions.assertEquals(1, error.high());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1-3-4", "2-3-"})
    void anItemWithMoreThanOneHyphenIsRejected(String input) {
        Assertions.assertEquals(LineSelectionException.Kind.MALFORMED_RANGE, kindOf(input));
    }

    @Test
    void theErrorCarriesTheOffendingText() {
        Assertions.assertEquals("a", errorFor("1-a").input());
        Assertions.assertEquals("5", errorFor("2,5").input());
        Assertions.assertEquals("1-3-4", errorFor("1-3-4").input());
        Assertions.assertEquals("1-", errorFor("1-").input());
        Assertions.assertEquals("1,,3", errorFor("1,,3").input());
    }

    @Test
    void allSelectsEveryLine() {
        Assertions.assertEquals(List.of(1, 2, 3, 4), List.copyOf(LineSelection.all().lines()));
        Assertions.assertTrue(LineSelection.all().coversEveryLine());
    }

    private static LineSelectionException errorFor(String input) {
        return Assertions.assertThrows(LineSelectionException.class, () -> LineSelectionParser.parse(input));
    }

    private static LineSelectionException.Kind kindOf(String input) {
        return errorFor(input).kind();
    }
}
```

- [ ] Add stubs: the record and the exception in full; `parse` throws `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParserTest"` and expect FAIL: every parser test throws `UnsupportedOperationException`.
- [ ] Implement `parse`:
  1. Split the input on `,` with `split(",", -1)`, so empty items are kept.
  2. For each item: if it is empty, throw `NOT_A_NUMBER` with the whole input as its text.
  3. Count the hyphens after the first character (a leading hyphen is a minus sign). More than one: throw `MALFORMED_RANGE` with the item.
  4. No hyphen: read the item as one number and add it.
  5. One hyphen: the text before it is the lower bound and the text after it the upper bound. If either is empty, throw `NOT_A_NUMBER` with the item. Read both numbers. If lower is above upper, throw `REVERSED_RANGE` with both. Add every number from lower to upper.
  6. Reading a number: it must match `-?[0-9]+` (ASCII digits only), otherwise `NOT_A_NUMBER` with that text. Parse with `Integer.parseInt`; on `NumberFormatException` (overflow), or a value outside 1 to 4, throw `OUT_OF_RANGE` with that text.

  There are no letters to fold, so SEL-6's case rule has nothing to act on.
- [ ] Run the same command and expect PASS, 28 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: parse line selections`.

---

## Task 4: Suggestions for line selections and existing text

**Covers:** TAB-2, TAB-3, TAB-4, TAB-7, and the filtering rule of TAB-5.

**Files:**
- Create: `command/SignSuggestions.java`
- Test: `command/SignSuggestionsTest.java`

**Interfaces:**

```java
public final class SignSuggestions {

    /** Where suggestions replace text, counted from the start of the argument, and what they are. */
    public record Suggested(int offset, @NotNull List<String> values) {
        public static final Suggested NONE = new Suggested(0, List.of());
    }

    /** TAB-3 and TAB-4: completions of a line selection. Each value is the whole selection so far plus the addition. */
    public static @NotNull List<String> lineSelections(@NotNull String typed);

    /**
     * Suggestions for "<lines>" or "<lines> <text>" typed as one greedy argument.
     * @param withText false for commands that take only a selection (clear, copy, cut)
     * @param editableLines gives the editable form of the selected lines of the sign in view, or an empty list
     */
    public static @NotNull Suggested arguments(@NotNull String typed, boolean withText,
                                               @NotNull Function<LineSelection, List<String>> editableLines);
}
```

Steps:

- [ ] Write the failing test:

```java
class SignSuggestionsTest {

    static Stream<Arguments> selectionRows() {
        return Stream.of(
                Arguments.of("", List.of("1", "2", "3", "4")),
                Arguments.of("3", List.of("3-", "3,")),
                Arguments.of("4", List.of("4,")),
                Arguments.of("2-", List.of("2-3", "2-4")),
                Arguments.of("1,", List.of("1,2", "1,3", "1,4")),
                Arguments.of("4,1-", List.of("4,1-2", "4,1-3")),
                Arguments.of("1-2,3,3,3,", List.of("1-2,3,3,3,4")),
                Arguments.of("1-2", List.of("1-2,")),
                Arguments.of("1-4", List.of()),
                Arguments.of("1,2,3,4", List.of()),
                Arguments.of("5", List.of()),
                Arguments.of("a", List.of()),
                Arguments.of("1,,", List.of()),
                Arguments.of("4-", List.of()),
                Arguments.of("1-2-", List.of()),
                Arguments.of("1,2-", List.of("1,2-3", "1,2-4")),
                Arguments.of("3,2", List.of("3,2,")));
    }

    @ParameterizedTest
    @MethodSource("selectionRows")
    void aTypedSelectionGetsItsCompletions(String typed, List<String> expected) {
        Assertions.assertEquals(expected, SignSuggestions.lineSelections(typed));
    }

    @Test
    void beforeTheFirstSpaceTheSelectionIsCompleted() {
        SignSuggestions.Suggested suggested = SignSuggestions.arguments("2-", true, selection -> List.of());

        Assertions.assertEquals(new SignSuggestions.Suggested(0, List.of("2-3", "2-4")), suggested);
    }

    @Test
    void afterTheSelectionTheExistingTextOfThoseLinesIsOffered() {
        SignSuggestions.Suggested suggested = SignSuggestions.arguments("1,3 ", true,
                selection -> selection.lines().equals(new TreeSet<>(List.of(1, 3))) ? List.of("&cShop", "Open") : List.of());

        Assertions.assertEquals(new SignSuggestions.Suggested(4, List.of("&cShop", "Open")), suggested);
    }

    @Test
    void existingTextIsFilteredByWhatIsTyped() {
        SignSuggestions.Suggested suggested = SignSuggestions.arguments("1,3 Op", true, selection -> List.of("&cShop", "Open"));

        Assertions.assertEquals(new SignSuggestions.Suggested(4, List.of("Open")), suggested);
    }

    @Test
    void emptyLinesAndRepeatsAreNotOffered() {
        SignSuggestions.Suggested suggested = SignSuggestions.arguments("1-4 ", true, selection -> List.of("A", "", "A", "B"));

        Assertions.assertEquals(List.of("A", "B"), suggested.values());
    }

    @Test
    void anInvalidSelectionBeforeTheTextOffersNothing() {
        Assertions.assertEquals(SignSuggestions.Suggested.NONE,
                SignSuggestions.arguments("9 ", true, selection -> List.of("A")));
    }

    @Test
    void aCommandWithoutTextOffersNothingAfterTheSelection() {
        Assertions.assertEquals(SignSuggestions.Suggested.NONE,
                SignSuggestions.arguments("1 ", false, selection -> List.of("A")));
    }
}
```

- [ ] Add stubs that throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.command.SignSuggestionsTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `lineSelections(typed)`. Every `LineSelectionParser.parse` call is wrapped so an `IllegalArgumentException` gives an empty list (TAB-7):
  - Empty: `1`, `2`, `3`, `4`.
  - Ends with `,`: parse the text before the comma as the earlier selection. Suggest `typed + n` for each `n` from 1 to 4 not in it.
  - Ends with `-`: split at the last comma. The earlier selection is the parse of the part before it (empty if there is no comma). The range start is the part after it without the hyphen; it must be a single digit 1 to 4. Suggest `typed + end` for `end` from start + 1 up to 4, stopping at the first `end` the earlier selection holds.
  - Otherwise: parse the whole text. If it covers every line, suggest nothing. Take the last item (after the last comma). If it is a single number `n`, `n` is below 4, and the earlier selection does not hold `n + 1`, suggest `typed + "-"`. Then suggest `typed + ","`.
- [ ] Implement `arguments(typed, withText, editableLines)`:
  - No space in `typed`: `new Suggested(0, lineSelections(typed))`.
  - A space, and `withText` is false: `NONE`.
  - Otherwise split at the first space. Parse the selection (invalid: `NONE`). Call `editableLines`, keep values that are not empty and start with the text typed after the space, drop repeats, keep order. The offset is the index after the first space.
- [ ] Run the same command and expect PASS, 23 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: suggest line selections and existing sign text`.

---

## Task 5: Text formatting

**Covers:** FMT-1 to FMT-13.

**Files:**
- Create: `text/SignTextFormat.java`
- Test: `text/SignTextFormatTest.java`

**Interfaces:**

```java
public final class SignTextFormat {
    /** Section 6.1. Never parses MiniMessage; produces only text, colour and the five styles. */
    public static @NotNull Component toComponent(@NotNull String input);

    /** Section 6.2. */
    public static @NotNull String toEditable(@NotNull Component line);
}
```

The component `toComponent` produces has one fixed shape, so equality is testable (decision P-5):

- No text: `Component.empty()`.
- One run with no colour and no style: `Component.text(content)`.
- Otherwise: `Component.text().append(run1).append(run2)...build()`, where each run is `Component.text(content, style)` and `style` holds the colour (or none) and only the styles that are on. Runs with empty content are dropped. Neighbouring runs with equal style are one run.

Steps:

- [ ] Write the failing test:

```java
class SignTextFormatTest {

    private static Component run(String text, TextColor colour, TextDecoration... styles) {
        Style.Builder style = Style.style();
        if (colour != null) {
            style.color(colour);
        }
        for (TextDecoration decoration : styles) {
            style.decoration(decoration, true);
        }
        return Component.text(text, style.build());
    }

    private static Component runs(Component... runs) {
        return Component.text().append(runs).build();
    }

    // Section 6.1, row by row.

    @Test
    void aColourCodeColoursTheTextAfterIt() {
        Assertions.assertEquals(runs(run("HELLO", NamedTextColor.AQUA)), SignTextFormat.toComponent("&bHELLO"));
    }

    @Test
    void codesIgnoreCase() {
        Assertions.assertEquals(runs(run("Hello", NamedTextColor.GREEN)), SignTextFormat.toComponent("&AHello"));
        Assertions.assertEquals(runs(run("x", null, TextDecoration.BOLD)), SignTextFormat.toComponent("&Lx"));
    }

    @Test
    void aResetClearsColourAndStyles() {
        Assertions.assertEquals(runs(run("Bold ", null, TextDecoration.BOLD), run("plain", null)),
                SignTextFormat.toComponent("&lBold &rplain"));
    }

    @Test
    void everyStyleCodeSetsItsStyle() {
        Assertions.assertEquals(runs(run("x", null, TextDecoration.OBFUSCATED)), SignTextFormat.toComponent("&kx"));
        Assertions.assertEquals(runs(run("x", null, TextDecoration.STRIKETHROUGH)), SignTextFormat.toComponent("&mx"));
        Assertions.assertEquals(runs(run("x", null, TextDecoration.UNDERLINED)), SignTextFormat.toComponent("&nx"));
        Assertions.assertEquals(runs(run("x", null, TextDecoration.ITALIC)), SignTextFormat.toComponent("&ox"));
    }

    @Test
    void aColourCodeClearsEarlierStyles() {
        Assertions.assertEquals(runs(run("X", NamedTextColor.RED)), SignTextFormat.toComponent("&l&cX"));
        Assertions.assertEquals(runs(run("X", NamedTextColor.RED, TextDecoration.BOLD)), SignTextFormat.toComponent("&c&lX"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "a\\&b|a&b", "x&y|x&y", "x\\&y|x\\&y", "Arts & Crafts|Arts & Crafts", "Arts\\&Crafts|Arts&Crafts",
        "\\&#abcabc|&#abcabc", "\\&#abc|&#abc", "end&|end&", "&|&", "&#12|&#12", "&#xyzxyz|&#xyzxyz", "a\\b|a\\b"})
    void textWithoutAWorkingCodeStaysLiteral(String input, String expected) {
        Assertions.assertEquals(Component.text(expected), SignTextFormat.toComponent(input));
    }

    @Test
    void anAmpersandBeforeACodeLetterIsACodeEvenInsideAWord() {
        Assertions.assertEquals(runs(run("Arts", null), run("rafts", NamedTextColor.RED)),
                SignTextFormat.toComponent("Arts&Crafts"));
    }

    @Test
    void sixHexDigitsSetAnExactColour() {
        Assertions.assertEquals(runs(run("Color", TextColor.color(0xF0F0F0))), SignTextFormat.toComponent("&#f0f0f0Color"));
    }

    @Test
    void threeHexDigitsAreDoubled() {
        Assertions.assertEquals(runs(run("Text", TextColor.color(0x0088FF))), SignTextFormat.toComponent("&#08FText"));
    }

    @Test
    void hexColoursAreReadBeforeSingleCodes() {
        // "&#abcdef" is one colour, not "&#abc" followed by "def".
        Assertions.assertEquals(runs(run("x", TextColor.color(0xABCDEF))), SignTextFormat.toComponent("&#abcdefx"));
    }

    @Test
    void emptyInputIsAnEmptyLine() {
        Assertions.assertEquals(Component.empty(), SignTextFormat.toComponent(""));
        Assertions.assertEquals(Component.empty(), SignTextFormat.toComponent("&c"));
    }

    @Test
    void inputIsNeverReadAsMiniMessage() {
        Component line = SignTextFormat.toComponent("<click:run_command:'/op me'><red>x");

        Assertions.assertEquals(Component.text("<click:run_command:'/op me'><red>x"), line);
        Assertions.assertNull(line.clickEvent());
    }

    // Section 6.2, row by row.

    @Test
    void namedColoursAndStylesBecomeTheirCodes() {
        Assertions.assertEquals("&cHello", SignTextFormat.toEditable(Component.text("Hello", NamedTextColor.RED)));
        Assertions.assertEquals("&c&lHi", SignTextFormat.toEditable(
                Component.text("Hi", NamedTextColor.RED, TextDecoration.BOLD)));
    }

    @Test
    void anyOtherColourBecomesSixHexDigits() {
        Assertions.assertEquals("&#AABBCCcolor",
                SignTextFormat.toEditable(Component.text("color", TextColor.color(0xAABBCC))));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "&cHello|\\&cHello", "&#aabbcc|\\&#aabbcc", "&#abc|\\&#abc", "Arts & Crafts|Arts & Crafts", "x&y|x&y"})
    void aLiteralAmpersandIsEscapedOnlyWhereItWouldBeReadAsACode(String literal, String expected) {
        Assertions.assertEquals(expected, SignTextFormat.toEditable(Component.text(literal)));
    }

    @Test
    void nestedComponentsAreFlattenedWithInheritedStyle() {
        Component nested = Component.text("a", NamedTextColor.RED)
                .append(Component.text("b").decorate(TextDecoration.BOLD))
                .append(Component.text("c", NamedTextColor.BLUE));

        Assertions.assertEquals("&ca&lb&9c", SignTextFormat.toEditable(nested));
    }

    @Test
    void aStyleThatEndsIsWrittenAsAReset() {
        Assertions.assertEquals("&lBold &rplain",
                SignTextFormat.toEditable(runs(run("Bold ", null, TextDecoration.BOLD), run("plain", null))));
    }

    @Test
    void featuresTheEditableFormCannotExpressAreLeftOut() {
        Component rich = Component.text("x", NamedTextColor.RED)
                .clickEvent(ClickEvent.runCommand("/op me"))
                .hoverEvent(HoverEvent.showText(Component.text("hover")));

        Assertions.assertEquals("&cx", SignTextFormat.toEditable(rich));
    }

    // FMT-12.

    @ParameterizedTest
    @ValueSource(strings = {
        "", "plain", "&bHELLO", "&lBold &rplain", "a\\&b", "x\\&y", "Arts & Crafts", "Arts&Crafts", "&#f0f0f0Color",
        "&#08FText", "\\&#abcabc", "\\&#abc", "&c&lA&9B&r C", "&k&l&m&n&oAll", "&#123456a&#123456b", "\\\\&c"})
    void editableFormConvertsBackToAnEqualComponent(String input) {
        Component line = SignTextFormat.toComponent(input);

        Assertions.assertEquals(line, SignTextFormat.toComponent(SignTextFormat.toEditable(line)));
    }
}
```

- [ ] Add stubs that throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.text.SignTextFormatTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `toComponent` as one left-to-right scan that keeps a current colour, a current set of styles and a text buffer:
  - A helper `codeLengthAt(input, i)` answers how many characters after the `&` at `i` form a code: 7 for `#` plus six hex digits, 4 for `#` plus three hex digits (checked in that order, FMT-8), 1 for a colour, style or reset letter in either case, 0 otherwise.
  - At a backslash followed by `&` whose `codeLengthAt` is above 0: append a literal `&` to the buffer and skip both characters (FMT-6). Any other backslash is literal (FMT-7).
  - At `&` with `codeLengthAt` above 0: close the current run, then apply the code. A colour (named or hex) sets the colour and clears the styles (P-4). A style adds to the styles. `r` clears both. Three hex digits double each digit (FMT-4). Hex colours use `TextColor.color(int)`; letters use `NamedTextColor`.
  - Any other character, including an `&` with no code (FMT-5): append to the buffer.
  - At the end close the last run and build the fixed shape described above.
- [ ] Implement `toEditable`:
  1. Flatten: walk the component depth-first. A node's style is its own merged with its parent's (`style.merge(parent, Style.Merge.Strategy.IF_ABSENT_ON_TARGET)`). Each `TextComponent` with content yields a run of (content, colour, styles that are `TRUE`). Other component kinds yield nothing (FMT-13).
  2. Write the runs with a current state that starts as "no colour, no styles". For each run: if its state equals the current one, write nothing; if the colour is the same and its styles include all current styles, write only the added style codes; otherwise write the colour code (`&r` when it has no colour), then all of its style codes. Styles are written in the order `k l m n o`. A `NamedTextColor` writes its letter; any other colour writes `&#` and six upper-case hex digits (FMT-10).
  3. Write each run's content with a backslash before every `&` whose `codeLengthAt` is above 0 (FMT-11).
- [ ] Run the same command and expect PASS, 49 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: convert between ampersand codes and sign components`.

---

## Task 6: Help pages

**Covers:** HELP-1 to HELP-6, and the page list of TAB-6.

**Files:**
- Create: `help/HelpPages.java`
- Test: `help/HelpPagesTest.java`

**Interfaces:**

```java
public final class HelpPages {
    public static final int ENTRIES_PER_PAGE = 8;

    public record HelpEntry(@NotNull String permission, @NotNull String messageKey) { }

    /** @param number the page shown, from 1; @param count how many pages there are, at least 1 */
    public record Page(@NotNull List<HelpEntry> entries, int number, int count) { }

    /** The 15 entries in the order of spec section 4.2. */
    public static final List<HelpEntry> ENTRIES;

    public static @NotNull Page page(@NotNull Predicate<String> hasPermission, int requested);

    /** How many pages this sender has. */
    public static int pageCount(@NotNull Predicate<String> hasPermission);
}
```

Steps:

- [ ] Write the failing test:

```java
class HelpPagesTest {

    @Test
    void thereIsOneEntryPerSubcommandInTheDocumentedOrder() {
        Assertions.assertEquals(List.of(
                MessageKeys.HELP_USAGE_HELP, MessageKeys.HELP_USAGE_UI, MessageKeys.HELP_USAGE_SET,
                MessageKeys.HELP_USAGE_CLEAR, MessageKeys.HELP_USAGE_CANCEL, MessageKeys.HELP_USAGE_STATUS,
                MessageKeys.HELP_USAGE_COPY, MessageKeys.HELP_USAGE_CUT, MessageKeys.HELP_USAGE_PASTE,
                MessageKeys.HELP_USAGE_UNDO, MessageKeys.HELP_USAGE_REDO, MessageKeys.HELP_USAGE_WAX,
                MessageKeys.HELP_USAGE_UNWAX, MessageKeys.HELP_USAGE_VERSION, MessageKeys.HELP_USAGE_RELOAD),
                HelpPages.ENTRIES.stream().map(HelpPages.HelpEntry::messageKey).toList());
    }

    @Test
    void aSenderWithEveryPermissionGetsEightEntriesThenSeven() {
        HelpPages.Page first = HelpPages.page(node -> true, 1);
        HelpPages.Page second = HelpPages.page(node -> true, 2);

        Assertions.assertEquals(8, first.entries().size());
        Assertions.assertEquals(7, second.entries().size());
        Assertions.assertEquals(2, first.count());
        Assertions.assertEquals(HelpPages.ENTRIES.get(8), second.entries().getFirst());
    }

    @Test
    void entriesTheSenderMayNotUseAreLeftOut() {
        Set<String> granted = Set.of(Permissions.HELP, Permissions.SET, Permissions.WAX_BYPASS);

        HelpPages.Page page = HelpPages.page(granted::contains, 1);

        Assertions.assertEquals(List.of(MessageKeys.HELP_USAGE_HELP, MessageKeys.HELP_USAGE_SET),
                page.entries().stream().map(HelpPages.HelpEntry::messageKey).toList());
        Assertions.assertEquals(1, page.count());
    }

    @Test
    void exactlyEightEntriesAreOnePage() {
        Set<String> eight = HelpPages.ENTRIES.stream().limit(8).map(HelpPages.HelpEntry::permission)
                .collect(Collectors.toSet());

        Assertions.assertEquals(1, HelpPages.pageCount(eight::contains));
    }

    @Test
    void nineEntriesAreTwoPages() {
        Set<String> nine = HelpPages.ENTRIES.stream().limit(9).map(HelpPages.HelpEntry::permission)
                .collect(Collectors.toSet());

        Assertions.assertEquals(2, HelpPages.pageCount(nine::contains));
    }

    @Test
    void aPageAboveTheCountShowsTheLastPage() {
        HelpPages.Page page = HelpPages.page(node -> true, 99);

        Assertions.assertEquals(2, page.number());
        Assertions.assertEquals(7, page.entries().size());
    }

    @Test
    void aSenderWithNoPermissionGetsOneEmptyPage() {
        HelpPages.Page page = HelpPages.page(node -> false, 1);

        Assertions.assertEquals(new HelpPages.Page(List.of(), 1, 1), page);
    }
}
```

- [ ] Add stubs: `ENTRIES` as an empty list; the methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.help.HelpPagesTest"` and expect FAIL.
- [ ] Implement: `ENTRIES` pairs each of the 15 subcommand nodes in `Permissions` with its `HELP_USAGE_*` key. `page` filters by the predicate, computes `count = max(1, ceil(size / 8))`, clamps `requested` into `1..count`, and returns that slice.
- [ ] Run the same command and expect PASS, 7 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: page the help listing by permission`.

---

## Task 7: World seam, value types and history store

**Covers:** PLAT-4, PLAT-6, HIST-1, HIST-2, HIST-3, TEST-2 (the fake).

**Files:**
- Create: `edit/SignPosition.java`, `edit/SignFace.java`, `edit/SignAccess.java`, `history/HistoryEntry.java`, `history/SignHistory.java`
- Test: `history/SignHistoryTest.java`, and the fake `edit/FakeSignAccess.java`

**Interfaces:**

```java
public record SignPosition(@NotNull UUID world, int x, int y, int z) { }

public enum SignFace { FRONT, BACK }

/** The seam to the world. A list of lines always has four elements. */
public interface SignAccess {
    /** @return the four lines of that side, or null when the block is not a sign */
    @Nullable List<Component> readLines(@NotNull SignPosition position, @NotNull SignFace face);

    /** Writes and saves. @return false when the block is not a sign */
    boolean writeLines(@NotNull SignPosition position, @NotNull SignFace face, @NotNull List<Component> lines);

    /** @return false when the block is not a sign or is not waxed */
    boolean isWaxed(@NotNull SignPosition position);

    /** Sets the wax state and saves. @return false when the block is not a sign */
    boolean setWaxed(@NotNull SignPosition position, boolean waxed);

    /**
     * Calls the sign change event for other plugins.
     * @return the lines the event ended with, or empty when the event was cancelled or the player is gone
     */
    @NotNull Optional<List<Component>> callSignChange(@NotNull UUID player, @NotNull SignPosition position,
                                                      @NotNull SignFace face, @NotNull List<Component> staged);

    /** Shows one player these lines on that side, without changing the world. */
    void sendPreview(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face,
                     @NotNull List<Component> lines);

    /** Shows one player the block as it really is. */
    void sendRealSign(@NotNull UUID player, @NotNull SignPosition position);

    /** @return false when the editor could not be opened */
    boolean openEditor(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face);

    /** Plays the game's wax-on or wax-off feedback at the sign. */
    void playWaxFeedback(@NotNull SignPosition position, boolean waxed);
}

/** @param staged line index (0 to 3) to the component the edit staged; @param before all four lines before it */
public record HistoryEntry(@NotNull SignPosition position, @NotNull SignFace face,
                           @NotNull Map<Integer, Component> staged, @NotNull List<Component> before) {
    public HistoryEntry { staged = Map.copyOf(staged); before = List.copyOf(before); }
    public @NotNull HistoryEntry withBefore(@NotNull List<Component> newBefore);
}

/** Per-player undo and redo. Main thread only. */
public final class SignHistory {
    public void push(@NotNull UUID player, @NotNull HistoryEntry entry);           // discards everything redoable
    public @NotNull Optional<HistoryEntry> nextUndo(@NotNull UUID player);
    public @NotNull Optional<HistoryEntry> nextRedo(@NotNull UUID player);
    public void undone(@NotNull UUID player);                                      // position back by one
    public void redone(@NotNull UUID player, @NotNull List<Component> newBefore);  // HIST-8, position forward by one
    public int undoCount(@NotNull UUID player);
    public int redoCount(@NotNull UUID player);
    public void forget(@NotNull UUID player);
}
```

The fake, in the test tree, written in full because Tasks 8 to 14 use it:

```java
/** An in-memory world of signs. Records what the plugin asked the server to do. */
public final class FakeSignAccess implements SignAccess {

    public static final class FakeSign {
        public final Map<SignFace, List<Component>> lines = new EnumMap<>(SignFace.class);
        public boolean waxed;
    }

    public final Map<SignPosition, FakeSign> signs = new HashMap<>();
    /** Stands in for other plugins: staged lines in, final lines out, or empty to cancel. */
    public Function<List<Component>, Optional<List<Component>>> signChange = Optional::of;
    public boolean editorOpens = true;
    /** Runs while the editor is being opened; stands in for a plugin that cancels the opening. */
    public Runnable duringOpen = () -> { };
    /** In order: "event", "write", "preview", "real", "open", "wax-on", "wax-off", "feedback-on", "feedback-off". */
    public final List<String> calls = new ArrayList<>();
    public final List<List<Component>> previews = new ArrayList<>();
    public final List<Boolean> waxedDuringEvent = new ArrayList<>();

    /** Four lines of plain text; missing lines are empty. */
    public static @NotNull List<Component> lines(@NotNull String... texts) {
        List<Component> lines = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            lines.add(index < texts.length && !texts[index].isEmpty() ? Component.text(texts[index]) : Component.empty());
        }
        return List.copyOf(lines);
    }

    /** Places a sign whose front lines are these plain texts; missing lines and the back are empty. */
    public @NotNull FakeSign place(@NotNull SignPosition position, @NotNull String... front) {
        FakeSign sign = new FakeSign();
        sign.lines.put(SignFace.FRONT, lines(front));
        sign.lines.put(SignFace.BACK, lines());
        this.signs.put(position, sign);
        return sign;
    }

    @Override
    public @Nullable List<Component> readLines(@NotNull SignPosition position, @NotNull SignFace face) {
        FakeSign sign = this.signs.get(position);
        return sign == null ? null : sign.lines.get(face);
    }

    @Override
    public boolean writeLines(@NotNull SignPosition position, @NotNull SignFace face, @NotNull List<Component> lines) {
        FakeSign sign = this.signs.get(position);
        if (sign == null) {
            return false;
        }
        this.calls.add("write");
        sign.lines.put(face, List.copyOf(lines));
        return true;
    }

    @Override
    public boolean isWaxed(@NotNull SignPosition position) {
        FakeSign sign = this.signs.get(position);
        return sign != null && sign.waxed;
    }

    @Override
    public boolean setWaxed(@NotNull SignPosition position, boolean waxed) {
        FakeSign sign = this.signs.get(position);
        if (sign == null) {
            return false;
        }
        this.calls.add(waxed ? "wax-on" : "wax-off");
        sign.waxed = waxed;
        return true;
    }

    @Override
    public @NotNull Optional<List<Component>> callSignChange(@NotNull UUID player, @NotNull SignPosition position,
                                                             @NotNull SignFace face, @NotNull List<Component> staged) {
        this.calls.add("event");
        this.waxedDuringEvent.add(isWaxed(position));
        return this.signChange.apply(staged);
    }

    @Override
    public void sendPreview(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face,
                            @NotNull List<Component> lines) {
        this.calls.add("preview");
        this.previews.add(List.copyOf(lines));
    }

    @Override
    public void sendRealSign(@NotNull UUID player, @NotNull SignPosition position) {
        this.calls.add("real");
    }

    @Override
    public boolean openEditor(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face) {
        this.calls.add("open");
        this.duringOpen.run();
        return this.editorOpens;
    }

    @Override
    public void playWaxFeedback(@NotNull SignPosition position, boolean waxed) {
        this.calls.add(waxed ? "feedback-on" : "feedback-off");
    }
}
```

Steps:

- [ ] Write the failing test:

```java
class SignHistoryTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 1, 64, 1);

    private final SignHistory history = new SignHistory();

    private static HistoryEntry entry(String staged) {
        return new HistoryEntry(POSITION, SignFace.FRONT, Map.of(0, Component.text(staged)),
                List.of(Component.text("old"), Component.empty(), Component.empty(), Component.empty()));
    }

    @Test
    void aNewPlayerHasNothingToUndoOrRedo() {
        Assertions.assertTrue(this.history.nextUndo(PLAYER).isEmpty());
        Assertions.assertTrue(this.history.nextRedo(PLAYER).isEmpty());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
    }

    @Test
    void theLatestPushIsTheNextUndo() {
        this.history.push(PLAYER, entry("a"));
        this.history.push(PLAYER, entry("b"));

        Assertions.assertEquals(entry("b"), this.history.nextUndo(PLAYER).orElseThrow());
        Assertions.assertEquals(2, this.history.undoCount(PLAYER));
    }

    @Test
    void anUndoneEntryBecomesTheNextRedo() {
        this.history.push(PLAYER, entry("a"));
        this.history.push(PLAYER, entry("b"));

        this.history.undone(PLAYER);

        Assertions.assertEquals(entry("a"), this.history.nextUndo(PLAYER).orElseThrow());
        Assertions.assertEquals(entry("b"), this.history.nextRedo(PLAYER).orElseThrow());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
        Assertions.assertEquals(1, this.history.redoCount(PLAYER));
    }

    @Test
    void aPushDiscardsEverythingThatCouldBeRedone() {
        this.history.push(PLAYER, entry("a"));
        this.history.push(PLAYER, entry("b"));
        this.history.undone(PLAYER);

        this.history.push(PLAYER, entry("c"));

        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
        Assertions.assertEquals(2, this.history.undoCount(PLAYER));
        Assertions.assertEquals(entry("c"), this.history.nextUndo(PLAYER).orElseThrow());
    }

    @Test
    void aRedoneEntryRemembersTheLinesItReplaced() {
        List<Component> current = List.of(Component.text("now"), Component.empty(), Component.empty(), Component.empty());
        this.history.push(PLAYER, entry("a"));
        this.history.undone(PLAYER);

        this.history.redone(PLAYER, current);

        Assertions.assertEquals(current, this.history.nextUndo(PLAYER).orElseThrow().before());
        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
    }

    @Test
    void historyIsPerPlayerAndHasNoLimit() {
        UUID other = UUID.randomUUID();
        for (int count = 0; count < 500; count++) {
            this.history.push(PLAYER, entry("x" + count));
        }

        Assertions.assertEquals(500, this.history.undoCount(PLAYER));
        Assertions.assertEquals(0, this.history.undoCount(other));
    }

    @Test
    void forgettingAPlayerEmptiesTheirHistory() {
        this.history.push(PLAYER, entry("a"));

        this.history.forget(PLAYER);

        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }
}
```

- [ ] Add the records, the enum, the interface and `FakeSignAccess` in full. Add `SignHistory` with methods that throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.history.SignHistoryTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `SignHistory`: a `HashMap<UUID, Timeline>`, where the private `Timeline` holds an `ArrayList<HistoryEntry>` and an `int applied` (how many entries are applied). `push` removes the entries from `applied` to the end, appends, and increments. `nextUndo` is entry `applied - 1`; `nextRedo` is entry `applied`. `undone` decrements. `redone` replaces entry `applied` with `withBefore(newBefore)` and increments. `undone` and `redone` do nothing when there is no such entry.
- [ ] Run the same command and expect PASS, 7 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: add the world seam, value types and history store`.

---

## Task 8: Edit pipeline and wax bypass

**Covers:** PIPE-1 to PIPE-11, WAX-10 to WAX-14, the four outcomes of section 8.2, PLAT-9.

**Files:**
- Create: `edit/EditRequest.java`, `edit/EditResult.java`, `edit/SignEditService.java`
- Test: `edit/SignEditServiceTest.java`

**Interfaces:**

```java
/** @param staged line index (0 to 3) to the component to write there */
public record EditRequest(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face,
                          @NotNull Map<Integer, Component> staged, boolean mayBypassWax, boolean recordHistory) {
    public EditRequest { staged = Map.copyOf(staged); }
}

public sealed interface EditResult {
    /** The text changed. staged is what the plugin proposed; after is what was saved. */
    record Changed(@NotNull List<Component> before, @NotNull List<Component> staged,
                   @NotNull List<Component> after) implements EditResult {
        public boolean modifiedByAnotherPlugin() { return !this.staged.equals(this.after); }
    }
    /** The edit asked for the text the sign already had. */
    record Unchanged(@NotNull List<Component> lines) implements EditResult { }
    /** Another plugin cancelled the sign change event. */
    record Forbidden() implements EditResult { }
    /** Another plugin put the old text back without cancelling. */
    record Reverted() implements EditResult { }
    record SignGone() implements EditResult { }
    /** The sign is waxed and the player may not bypass wax. */
    record WaxedForbidden() implements EditResult { }
}

public final class SignEditService {
    public SignEditService(@NotNull SignAccess access, @NotNull SignHistory history);
    public @NotNull EditResult apply(@NotNull EditRequest request);
    /** True while this service is calling its own sign change event. Main thread only. */
    public boolean isApplying();
}
```

Steps:

- [ ] Write the failing test:

```java
class SignEditServiceTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 10, 64, -3);

    private final FakeSignAccess world = new FakeSignAccess();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);

    private EditRequest request(Map<Integer, Component> staged, boolean bypass) {
        return new EditRequest(PLAYER, POSITION, SignFace.FRONT, staged, bypass, true);
    }

    private List<Component> front() {
        return this.world.readLines(POSITION, SignFace.FRONT);
    }

    @Test
    void stagedLinesAreWrittenAndTheOthersAreKept() {
        this.world.place(POSITION, "a", "b", "c", "d");

        EditResult result = this.service.apply(request(Map.of(1, Component.text("X"), 3, Component.empty()), false));

        EditResult.Changed changed = Assertions.assertInstanceOf(EditResult.Changed.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("a", "b", "c", "d"), changed.before());
        Assertions.assertEquals(FakeSignAccess.lines("a", "X", "c", ""), changed.staged());
        Assertions.assertEquals(FakeSignAccess.lines("a", "X", "c", ""), changed.after());
        Assertions.assertFalse(changed.modifiedByAnotherPlugin());
        Assertions.assertEquals(FakeSignAccess.lines("a", "X", "c", ""), front());
        Assertions.assertEquals(List.of("event", "write"), this.world.calls);
    }

    @Test
    void theOtherSideIsNotTouched() {
        this.world.place(POSITION, "a").lines.put(SignFace.BACK, FakeSignAccess.lines("back"));

        this.service.apply(request(Map.of(0, Component.text("X")), false));

        Assertions.assertEquals(FakeSignAccess.lines("back"), this.world.readLines(POSITION, SignFace.BACK));
    }

    @Test
    void stagingTheTextTheSignAlreadyHasIsUnchanged() {
        this.world.place(POSITION, "a");

        EditResult result = this.service.apply(request(Map.of(0, Component.text("a")), false));

        Assertions.assertEquals(new EditResult.Unchanged(FakeSignAccess.lines("a")), result);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void aCancelledEventIsForbiddenAndNothingIsWritten() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.empty();

        EditResult result = this.service.apply(request(Map.of(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.Forbidden.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("a"), front());
        Assertions.assertEquals(List.of("event"), this.world.calls);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void linesChangedByAnotherPluginAreHonoured() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("censored"));

        EditResult result = this.service.apply(request(Map.of(0, Component.text("X")), false));

        EditResult.Changed changed = Assertions.assertInstanceOf(EditResult.Changed.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("censored"), changed.after());
        Assertions.assertTrue(changed.modifiedByAnotherPlugin());
        Assertions.assertEquals(FakeSignAccess.lines("censored"), front());
    }

    @Test
    void anEditPutBackByAnotherPluginIsReverted() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("a"));

        EditResult result = this.service.apply(request(Map.of(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.Reverted.class, result);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void aBlockThatIsNotASignIsGone() {
        EditResult result = this.service.apply(request(Map.of(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.SignGone.class, result);
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void aSignRemovedDuringTheEventIsGone() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> {
            this.world.signs.remove(POSITION);
            return Optional.of(staged);
        };

        Assertions.assertInstanceOf(EditResult.SignGone.class,
                this.service.apply(request(Map.of(0, Component.text("X")), false)));
    }

    @Test
    void aChangeIsPushedToHistoryWithItsStagedLinesAndTheLinesBefore() {
        this.world.place(POSITION, "a", "b");

        this.service.apply(request(Map.of(1, Component.text("X")), false));

        Assertions.assertEquals(new HistoryEntry(POSITION, SignFace.FRONT, Map.of(1, Component.text("X")),
                FakeSignAccess.lines("a", "b")), this.history.nextUndo(PLAYER).orElseThrow());
    }

    @Test
    void aRequestThatDoesNotRecordHistoryPushesNothing() {
        this.world.place(POSITION, "a");

        this.service.apply(new EditRequest(PLAYER, POSITION, SignFace.FRONT, Map.of(0, Component.text("X")), false, false));

        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void aWaxedSignIsRefusedWithoutTheBypassAndStaysAsItWas() {
        this.world.place(POSITION, "a").waxed = true;

        EditResult result = this.service.apply(request(Map.of(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.WaxedForbidden.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("a"), front());
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void withTheBypassAWaxedSignIsUnwaxedForTheEditAndWaxedAgain() {
        this.world.place(POSITION, "a").waxed = true;

        EditResult result = this.service.apply(request(Map.of(0, Component.text("X")), true));

        Assertions.assertInstanceOf(EditResult.Changed.class, result);
        Assertions.assertEquals(List.of("wax-off", "event", "write", "wax-on"), this.world.calls);
        Assertions.assertEquals(List.of(false), this.world.waxedDuringEvent);
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void waxIsPutBackWhenTheEditIsRejected() {
        this.world.place(POSITION, "a").waxed = true;
        this.world.signChange = staged -> Optional.empty();

        this.service.apply(request(Map.of(0, Component.text("X")), true));

        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void waxIsPutBackWhenTheEditFails() {
        this.world.place(POSITION, "a").waxed = true;
        this.world.signChange = staged -> {
            throw new IllegalStateException("another plugin broke");
        };

        Assertions.assertThrows(IllegalStateException.class,
                () -> this.service.apply(request(Map.of(0, Component.text("X")), true)));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertFalse(this.service.isApplying());
    }

    @Test
    void anUnwaxedSignIsNeverWaxedByAnEdit() {
        this.world.place(POSITION, "a");

        this.service.apply(request(Map.of(0, Component.text("X")), true));

        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertEquals(List.of("event", "write"), this.world.calls);
    }

    @Test
    void theServiceReportsThatItIsApplyingOnlyDuringItsOwnEvent() {
        this.world.place(POSITION, "a");
        List<Boolean> seen = new ArrayList<>();
        this.world.signChange = staged -> {
            seen.add(this.service.isApplying());
            return Optional.of(staged);
        };

        this.service.apply(request(Map.of(0, Component.text("X")), false));

        Assertions.assertEquals(List.of(true), seen);
        Assertions.assertFalse(this.service.isApplying());
    }
}
```

- [ ] Add stubs: the record and sealed interface in full; the service methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.edit.SignEditServiceTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `apply`:
  1. `before = access.readLines(position, face)`. Null: return `SignGone` (PIPE-1).
  2. `waxed = access.isWaxed(position)`. Waxed without `mayBypassWax`: return `WaxedForbidden` (WAX-10). Waxed with it: `access.setWaxed(position, false)` (WAX-11).
  3. In a `try` whose `finally` calls `access.setWaxed(position, true)` only when step 2 removed wax (WAX-12, WAX-13):
     - `staged` = a copy of `before` with each staged index replaced (PIPE-4).
     - Set the `applying` flag, call `access.callSignChange`, and clear the flag in an inner `finally`.
     - Empty result: return `Forbidden` (PIPE-6).
     - `access.writeLines(position, face, finalLines)` false: return `SignGone` (PIPE-11).
     - `after = access.readLines(position, face)`. Null: return `SignGone`.
     - `before.equals(after)`: return `Unchanged(after)` when `staged.equals(after)`, otherwise `Reverted`.
     - Otherwise, when `recordHistory` is set, push `new HistoryEntry(position, face, request.staged(), before)` (PIPE-9). Return `Changed(before, staged, after)`.
- [ ] Run the same command and expect PASS, 16 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: add the edit pipeline with the wax bypass`.

---

## Task 9: Undo and redo

**Covers:** HIST-4 to HIST-12.

**Files:**
- Create: `edit/HistoryResult.java`
- Modify: `edit/SignEditService.java` (add `undo` and `redo`)
- Test: `edit/SignEditServiceHistoryTest.java`

**Interfaces:**

```java
public sealed interface HistoryResult {
    record NothingToUndo() implements HistoryResult { }
    record NothingToRedo() implements HistoryResult { }
    /** The pipeline ran. Its result says whether the sign changed. */
    record Applied(@NotNull EditResult result) implements HistoryResult { }
}

// SignEditService
public @NotNull HistoryResult undo(@NotNull UUID player, boolean mayBypassWax);
public @NotNull HistoryResult redo(@NotNull UUID player, boolean mayBypassWax);
```

Steps:

- [ ] Write the failing test:

```java
class SignEditServiceHistoryTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 0, 70, 0);

    private final FakeSignAccess world = new FakeSignAccess();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);

    private void edit(int index, String text) {
        this.service.apply(new EditRequest(PLAYER, POSITION, SignFace.FRONT, Map.of(index, Component.text(text)), false, true));
    }

    private List<Component> front() {
        return this.world.readLines(POSITION, SignFace.FRONT);
    }

    @Test
    void withNoHistoryThereIsNothingToUndoOrRedo() {
        Assertions.assertInstanceOf(HistoryResult.NothingToUndo.class, this.service.undo(PLAYER, false));
        Assertions.assertInstanceOf(HistoryResult.NothingToRedo.class, this.service.redo(PLAYER, false));
    }

    @Test
    void undoPutsBackOnlyTheLinesTheEditStaged() {
        this.world.place(POSITION, "a", "b");
        edit(0, "X");
        this.world.writeLines(POSITION, SignFace.FRONT, FakeSignAccess.lines("X", "changed later"));

        HistoryResult result = this.service.undo(PLAYER, false);

        HistoryResult.Applied applied = Assertions.assertInstanceOf(HistoryResult.Applied.class, result);
        Assertions.assertInstanceOf(EditResult.Changed.class, applied.result());
        Assertions.assertEquals(FakeSignAccess.lines("a", "changed later"), front());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
        Assertions.assertEquals(1, this.history.redoCount(PLAYER));
    }

    @Test
    void redoWritesTheStagedTextAgain() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.service.undo(PLAYER, false);

        this.service.redo(PLAYER, false);

        Assertions.assertEquals(FakeSignAccess.lines("X"), front());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
    }

    @Test
    void undoingARedoRestoresWhatWasThereJustBeforeTheRedo() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.service.undo(PLAYER, false);
        this.world.writeLines(POSITION, SignFace.FRONT, FakeSignAccess.lines("someone else"));
        this.service.redo(PLAYER, false);

        this.service.undo(PLAYER, false);

        Assertions.assertEquals(FakeSignAccess.lines("someone else"), front());
    }

    @Test
    void undoAndRedoDoNotAddHistoryEntries() {
        this.world.place(POSITION, "a");
        edit(0, "X");

        this.service.undo(PLAYER, false);
        this.service.redo(PLAYER, false);

        Assertions.assertEquals(1, this.history.undoCount(PLAYER) + this.history.redoCount(PLAYER));
    }

    @Test
    void aRejectedUndoLeavesThePositionWhereItWas() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signChange = staged -> Optional.empty();

        HistoryResult result = this.service.undo(PLAYER, false);

        Assertions.assertInstanceOf(EditResult.Forbidden.class,
                Assertions.assertInstanceOf(HistoryResult.Applied.class, result).result());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
        Assertions.assertEquals(FakeSignAccess.lines("X"), front());
    }

    @Test
    void undoOnASignThatIsGoneLeavesThePositionWhereItWas() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signs.remove(POSITION);

        HistoryResult result = this.service.undo(PLAYER, false);

        Assertions.assertInstanceOf(EditResult.SignGone.class,
                Assertions.assertInstanceOf(HistoryResult.Applied.class, result).result());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
    }

    @Test
    void undoOnAWaxedSignNeedsTheBypass() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signs.get(POSITION).waxed = true;

        HistoryResult refused = this.service.undo(PLAYER, false);
        HistoryResult allowed = this.service.undo(PLAYER, true);

        Assertions.assertInstanceOf(EditResult.WaxedForbidden.class, ((HistoryResult.Applied) refused).result());
        Assertions.assertInstanceOf(EditResult.Changed.class, ((HistoryResult.Applied) allowed).result());
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void anUndoThatFindsTheOldTextAlreadyThereStillMovesBack() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.writeLines(POSITION, SignFace.FRONT, FakeSignAccess.lines("a"));

        HistoryResult result = this.service.undo(PLAYER, false);

        Assertions.assertInstanceOf(EditResult.Unchanged.class, ((HistoryResult.Applied) result).result());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void anEntryStillWorksAfterTheSignWasReplacedAtTheSamePosition() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signs.remove(POSITION);
        this.world.place(POSITION, "new sign");

        this.service.undo(PLAYER, false);

        Assertions.assertEquals(FakeSignAccess.lines("a"), front());
    }

    @Test
    void severalEditsAreUndoneNewestFirst() {
        this.world.place(POSITION, "a", "b");
        edit(0, "X");
        edit(1, "Y");

        this.service.undo(PLAYER, false);
        Assertions.assertEquals(FakeSignAccess.lines("X", "b"), front());
        this.service.undo(PLAYER, false);
        Assertions.assertEquals(FakeSignAccess.lines("a", "b"), front());
    }
}
```

- [ ] Add stubs: the sealed interface in full; `undo` and `redo` throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.edit.SignEditServiceHistoryTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement:
  - `undo`: take `history.nextUndo(player)`; none: `NothingToUndo`. Build the staged map: for each index the entry staged, the entry's `before` line at that index (HIST-5). Call `apply` with the entry's position and face and `recordHistory = false`. When the result is `Changed` or `Unchanged`, call `history.undone(player)` (HIST-9). Return `Applied(result)`.
  - `redo`: take `history.nextRedo(player)`; none: `NothingToRedo`. Call `apply` with the entry's staged map and `recordHistory = false`. On `Changed`, call `history.redone(player, changed.before())`; on `Unchanged`, call `history.redone(player, unchanged.lines())` (HIST-8). Return `Applied(result)`.
  - Only lines pass through, so dye, glow, wax, material and orientation are never touched (HIST-11).
- [ ] Run the same command and expect PASS, 11 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: undo and redo sign edits`.

---

## Task 10: Wax and unwax

**Covers:** WAX-1 to WAX-8.

**Files:**
- Create: `edit/WaxResult.java`
- Modify: `edit/SignEditService.java` (add `setWax`)
- Test: `edit/SignEditServiceWaxTest.java`

**Interfaces:**

```java
public sealed interface WaxResult {
    record Applied() implements WaxResult { }
    record Removed() implements WaxResult { }
    /** The sign was already in the requested state. */
    record Unchanged() implements WaxResult { }
    record SignGone() implements WaxResult { }
}

// SignEditService
public @NotNull WaxResult setWax(@NotNull SignPosition position, boolean waxed);
```

Steps:

- [ ] Write the failing test:

```java
class SignEditServiceWaxTest {

    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 5, 64, 5);

    private final FakeSignAccess world = new FakeSignAccess();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);

    @Test
    void waxingAnUnwaxedSignAppliesWaxAndPlaysTheWaxOnFeedback() {
        this.world.place(POSITION, "a");

        Assertions.assertInstanceOf(WaxResult.Applied.class, this.service.setWax(POSITION, true));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertEquals(List.of("wax-on", "feedback-on"), this.world.calls);
    }

    @Test
    void unwaxingAWaxedSignRemovesWaxAndPlaysTheWaxOffFeedback() {
        this.world.place(POSITION, "a").waxed = true;

        Assertions.assertInstanceOf(WaxResult.Removed.class, this.service.setWax(POSITION, false));
        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertEquals(List.of("wax-off", "feedback-off"), this.world.calls);
    }

    @Test
    void aSignAlreadyInTheRequestedStateIsUnchangedAndSilent() {
        this.world.place(POSITION, "a").waxed = true;

        Assertions.assertInstanceOf(WaxResult.Unchanged.class, this.service.setWax(POSITION, true));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void anUnwaxedSignAskedToUnwaxIsUnchanged() {
        this.world.place(POSITION, "a");

        Assertions.assertInstanceOf(WaxResult.Unchanged.class, this.service.setWax(POSITION, false));
    }

    @Test
    void aBlockThatIsNotASignIsGone() {
        Assertions.assertInstanceOf(WaxResult.SignGone.class, this.service.setWax(POSITION, true));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void waxChangesLeaveTheTextAndTheHistoryAlone() {
        this.world.place(POSITION, "a");

        this.service.setWax(POSITION, true);

        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.readLines(POSITION, SignFace.FRONT));
        Assertions.assertEquals(0, this.history.undoCount(UUID.randomUUID()));
        Assertions.assertFalse(this.world.calls.contains("event"));
    }
}
```

- [ ] Add stubs: the sealed interface in full; `setWax` throws `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.edit.SignEditServiceWaxTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `setWax`: `access.readLines(position, SignFace.FRONT)` null: `SignGone`. `access.isWaxed(position) == waxed`: `Unchanged` (WAX-2). Otherwise `access.setWaxed(position, waxed)`; false: `SignGone`; then `access.playWaxFeedback(position, waxed)` (WAX-5) and return `Applied` or `Removed`. No item is involved (WAX-6) and nothing is pushed to history (WAX-7).
- [ ] Run the same command and expect PASS, 6 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: wax and unwax signs`.

---

## Task 11: Clipboard, copy and cut

**Covers:** CLIP-1 to CLIP-8, CLIP-12, WAX-9.

**Files:**
- Create: `clipboard/Clipboards.java`, `clipboard/CopyResult.java`, `clipboard/CutResult.java`
- Test: `clipboard/ClipboardsTest.java`

**Interfaces:**

```java
public sealed interface CopyResult {
    /** @param clipboard line index (0 to 3) to the copied component; a missing index is an unset line */
    record Copied(@NotNull Map<Integer, Component> clipboard) implements CopyResult { }
    record SignGone() implements CopyResult { }
}

public sealed interface CutResult {
    /** @param notEmptied selected lines that another plugin kept from being blanked, by index (CLIP-8) */
    record Cut(@NotNull Map<Integer, Component> clipboard, @NotNull Map<Integer, Component> notEmptied) implements CutResult { }
    /** The edit did not go through; the clipboard was not replaced. */
    record Rejected(@NotNull EditResult result) implements CutResult { }
}

/** Per-player clipboards, and the two commands that fill them. Main thread only. */
public final class Clipboards {
    public Clipboards(@NotNull SignAccess access, @NotNull SignEditService service);
    public @NotNull CopyResult copy(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face,
                                    @NotNull LineSelection selection);
    public @NotNull CutResult cut(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face,
                                  @NotNull LineSelection selection, boolean mayBypassWax);
    /** @return the player's clipboard; an empty map when nothing was copied */
    public @NotNull Map<Integer, Component> contents(@NotNull UUID player);
    public void forget(@NotNull UUID player);
}
```

Steps:

- [ ] Write the failing test:

```java
class ClipboardsTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 2, 64, 2);

    private final FakeSignAccess world = new FakeSignAccess();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);
    private final Clipboards clipboards = new Clipboards(this.world, this.service);

    private static LineSelection lines(Integer... numbers) {
        return new LineSelection(new TreeSet<>(List.of(numbers)));
    }

    @Test
    void aNewPlayerHasAnEmptyClipboard() {
        Assertions.assertTrue(this.clipboards.contents(PLAYER).isEmpty());
    }

    @Test
    void copyStoresTheSelectedLinesUnderTheirLineAndLeavesTheRestUnset() {
        this.world.place(POSITION, "a", "b", "c", "d");

        CopyResult result = this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, lines(1, 3));

        Map<Integer, Component> expected = Map.of(0, Component.text("a"), 2, Component.text("c"));
        Assertions.assertEquals(new CopyResult.Copied(expected), result);
        Assertions.assertEquals(expected, this.clipboards.contents(PLAYER));
    }

    @Test
    void copyKeepsFormattingAndCopiesEmptyLinesAsEmpty() {
        Component fancy = Component.text("Shop", NamedTextColor.RED).clickEvent(ClickEvent.runCommand("/shop"));
        this.world.place(POSITION, "a").lines.put(SignFace.FRONT, List.of(fancy, Component.empty(), Component.empty(), Component.empty()));

        this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, LineSelection.all());

        Assertions.assertEquals(fancy, this.clipboards.contents(PLAYER).get(0));
        Assertions.assertEquals(Component.empty(), this.clipboards.contents(PLAYER).get(1));
        Assertions.assertEquals(4, this.clipboards.contents(PLAYER).size());
    }

    @Test
    void copyOnlyReadsEvenFromAWaxedSign() {
        this.world.place(POSITION, "a").waxed = true;

        Assertions.assertInstanceOf(CopyResult.Copied.class,
                this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, LineSelection.all()));
        Assertions.assertTrue(this.world.calls.isEmpty());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void copyFromABlockThatIsNotASignIsGoneAndKeepsTheOldClipboard() {
        this.world.place(POSITION, "a");
        this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, lines(1));
        this.world.signs.remove(POSITION);

        Assertions.assertInstanceOf(CopyResult.SignGone.class,
                this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, lines(1)));
        Assertions.assertEquals(Map.of(0, Component.text("a")), this.clipboards.contents(PLAYER));
    }

    @Test
    void copyTakesTheSideItIsGiven() {
        this.world.place(POSITION, "front").lines.put(SignFace.BACK, FakeSignAccess.lines("back"));

        this.clipboards.copy(PLAYER, POSITION, SignFace.BACK, lines(1));

        Assertions.assertEquals(Component.text("back"), this.clipboards.contents(PLAYER).get(0));
    }

    @Test
    void cutStoresTheLinesBlanksThemAndRecordsHistory() {
        this.world.place(POSITION, "a", "b", "c");

        CutResult result = this.clipboards.cut(PLAYER, POSITION, SignFace.FRONT, lines(1, 2), false);

        CutResult.Cut cut = Assertions.assertInstanceOf(CutResult.Cut.class, result);
        Assertions.assertEquals(Map.of(0, Component.text("a"), 1, Component.text("b")), cut.clipboard());
        Assertions.assertTrue(cut.notEmptied().isEmpty());
        Assertions.assertEquals(FakeSignAccess.lines("", "", "c"), this.world.readLines(POSITION, SignFace.FRONT));
        Assertions.assertEquals(cut.clipboard(), this.clipboards.contents(PLAYER));
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
    }

    @Test
    void aRejectedCutKeepsTheOldClipboard() {
        this.world.place(POSITION, "a", "b");
        this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, lines(2));
        this.world.signChange = staged -> Optional.empty();

        CutResult result = this.clipboards.cut(PLAYER, POSITION, SignFace.FRONT, lines(1), false);

        Assertions.assertInstanceOf(EditResult.Forbidden.class,
                Assertions.assertInstanceOf(CutResult.Rejected.class, result).result());
        Assertions.assertEquals(Map.of(1, Component.text("b")), this.clipboards.contents(PLAYER));
    }

    @Test
    void cutOnAWaxedSignWithoutTheBypassIsRejected() {
        this.world.place(POSITION, "a").waxed = true;

        CutResult result = this.clipboards.cut(PLAYER, POSITION, SignFace.FRONT, lines(1), false);

        Assertions.assertInstanceOf(EditResult.WaxedForbidden.class, ((CutResult.Rejected) result).result());
        Assertions.assertTrue(this.clipboards.contents(PLAYER).isEmpty());
    }

    @Test
    void cuttingLinesThatAreAlreadyEmptyStillFillsTheClipboard() {
        this.world.place(POSITION);

        CutResult result = this.clipboards.cut(PLAYER, POSITION, SignFace.FRONT, lines(1), false);

        Assertions.assertEquals(Map.of(0, Component.empty()), Assertions.assertInstanceOf(CutResult.Cut.class, result).clipboard());
    }

    @Test
    void linesAnotherPluginKeptFromBeingBlankedAreReported() {
        this.world.place(POSITION, "a", "b");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("", "kept"));

        CutResult result = this.clipboards.cut(PLAYER, POSITION, SignFace.FRONT, lines(1, 2), false);

        Assertions.assertEquals(Map.of(1, Component.text("kept")),
                Assertions.assertInstanceOf(CutResult.Cut.class, result).notEmptied());
    }

    @Test
    void aCutPutBackByAnotherPluginIsRejected() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("a"));

        Assertions.assertInstanceOf(EditResult.Reverted.class, ((CutResult.Rejected) this.clipboards.cut(
                PLAYER, POSITION, SignFace.FRONT, lines(1), false)).result());
    }

    @Test
    void forgettingAPlayerEmptiesTheirClipboard() {
        this.world.place(POSITION, "a");
        this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, lines(1));

        this.clipboards.forget(PLAYER);

        Assertions.assertTrue(this.clipboards.contents(PLAYER).isEmpty());
    }
}
```

- [ ] Add stubs: the sealed interfaces in full; `Clipboards` methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.clipboard.ClipboardsTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement:
  - `copy`: read the side's lines; null: `SignGone`. Build a map from `lineNumber - 1` to that line for each selected line number. Store an unmodifiable copy for the player and return `Copied`. No event, no write, no history (CLIP-3).
  - `cut`: read the side's lines; null: `Rejected(new EditResult.SignGone())`. Build the same map. Call `service.apply` with an empty component staged for each selected index and `recordHistory = true`. If the result is `Changed` or `Unchanged`: store the map (CLIP-6) and return `Cut(map, notEmptied)`, where `notEmptied` holds each selected index whose line in the result's final lines (`after` or `lines`) has non-empty plain text. Plain text comes from `PlainTextComponentSerializer.plainText().serialize(line)`. Any other result: `Rejected(result)`.
  - The clipboard is keyed by player only, so it is not tied to a sign, side or world (CLIP-12).
- [ ] Run the same command and expect PASS, 13 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: add the clipboard with copy and cut`.

---

## Task 12: Pending store and editor sessions

**Covers:** EDIT-3, EDIT-4, EDIT-5, EDIT-7 to EDIT-13, ERR-2, and the "at most one" rule of TGT-4.

**Files:**
- Create: `target/PendingAction.java`, `target/PendingActions.java`, `editor/EditorSession.java`, `editor/EditorSessions.java`, `editor/OpenResult.java`
- Test: `editor/EditorSessionsTest.java`

**Interfaces:**

```java
/** An action that can wait for a right-click. Permission-dependent choices are read when the command runs (P-7). */
public sealed interface PendingAction {
    record Copy(@NotNull LineSelection selection) implements PendingAction { }
    record Cut(@NotNull LineSelection selection, boolean mayBypassWax) implements PendingAction { }
    record Paste(@NotNull Map<Integer, Component> lines, boolean mayBypassWax) implements PendingAction { }
    record ChangeText(@NotNull Map<Integer, Component> staged, boolean mayBypassWax) implements PendingAction { }
    record OpenEditor(boolean mayBypassWax) implements PendingAction { }
    record Wax() implements PendingAction { }
    record Unwax() implements PendingAction { }
}

/** Per-player store of pending actions and editor sessions. Holds no rules. Main thread only. */
public final class PendingActions {
    public void setPending(@NotNull UUID player, @NotNull PendingAction action);
    public @NotNull Optional<PendingAction> pending(@NotNull UUID player);
    public @NotNull Optional<PendingAction> takePending(@NotNull UUID player);
    public void setSession(@NotNull EditorSession session);
    public @NotNull Optional<EditorSession> session(@NotNull UUID player);
    public @NotNull Optional<EditorSession> takeSession(@NotNull UUID player);
    public @NotNull Set<UUID> playersWithSessions();          // a copy
}

/**
 * @param original the side's four lines when the session started
 * @param editable the editable form of each line, as sent to the player
 * @param waxRemoved whether the plugin removed wax that it must put back
 * @param staged the lines the plugin wrote into the sign change event, or null before a submission
 */
public record EditorSession(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face,
                            @NotNull List<Component> original, @NotNull List<String> editable, boolean waxRemoved,
                            @Nullable List<Component> staged) {
    public @NotNull EditorSession withStaged(@NotNull List<Component> lines);
}

public sealed interface OpenResult {
    record Opened() implements OpenResult { }
    record SignGone() implements OpenResult { }
    record WaxedForbidden() implements OpenResult { }
    record Failed() implements OpenResult { }
}

public final class EditorSessions {
    /**
     * @param pipelineRunning true while SignEditService calls its own sign change event; such events are not submissions
     * @param mainThread runs clean-up on the next tick after a submission (P-8)
     */
    public EditorSessions(@NotNull SignAccess access, @NotNull PendingActions store, @NotNull SignHistory history,
                          @NotNull BooleanSupplier pipelineRunning, @NotNull Executor mainThread);

    /** /sign ui: starts a session and opens the editor. */
    public @NotNull OpenResult open(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face,
                                    boolean mayBypassWax);

    /** The game is opening the editor itself: start a session and send the preview, but do not open anything. */
    public void startFromGame(@NotNull UUID player, @NotNull SignPosition position, @NotNull SignFace face);

    /** Another plugin cancelled an opening this plugin asked for. Ends the session for that sign, if any. */
    public void openingCancelled(@NotNull UUID player, @NotNull SignPosition position);

    /** EDIT-7, EDIT-8. @return the lines to write into the event, or empty when this is not a session's submission */
    public @NotNull Optional<List<Component>> convert(@NotNull UUID player, @NotNull SignPosition position,
                                                      @NotNull SignFace face, @NotNull List<String> submitted);

    /** EDIT-9 to EDIT-11. @return what to report, or empty when this is not a session's submission */
    public @NotNull Optional<EditResult> finish(@NotNull UUID player, @NotNull SignPosition position,
                                                @NotNull SignFace face, boolean cancelled,
                                                @NotNull List<Component> finalLines);

    /** EDIT-12. @return whether a session was ended */
    public boolean end(@NotNull UUID player);

    public void endAll();
}
```

Steps:

- [ ] Write the failing test:

```java
class EditorSessionsTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 3, 64, 3);
    private static final SignPosition OTHER = new SignPosition(POSITION.world(), 9, 64, 9);
    private static final Component RICH = Component.text("Shop", NamedTextColor.RED)
            .clickEvent(ClickEvent.runCommand("/shop"));
    private static final List<Component> ORIGINAL = List.of(RICH, Component.text("b"), Component.empty(), Component.empty());
    private static final Component NEW = SignTextFormat.toComponent("&aNew");

    private final FakeSignAccess world = new FakeSignAccess();
    private final PendingActions store = new PendingActions();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);
    private final EditorSessions sessions = new EditorSessions(this.world, this.store, this.history,
            this.service::isApplying, Runnable::run);

    @BeforeEach
    void placeTheSign() {
        this.world.place(POSITION).lines.put(SignFace.FRONT, ORIGINAL);
    }

    private List<Component> submit(String... texts) {
        return this.sessions.convert(PLAYER, POSITION, SignFace.FRONT, List.of(texts)).orElseThrow();
    }

    @Test
    void openingShowsThePlayerTheEditableFormThenOpensTheEditor() {
        OpenResult result = this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);

        Assertions.assertInstanceOf(OpenResult.Opened.class, result);
        Assertions.assertEquals(List.of("preview", "open"), this.world.calls);
        Assertions.assertEquals(List.of(Component.text("&cShop"), Component.text("b"), Component.empty(), Component.empty()),
                this.world.previews.getFirst());
        Assertions.assertEquals(ORIGINAL, this.world.readLines(POSITION, SignFace.FRONT));
        EditorSession session = this.store.session(PLAYER).orElseThrow();
        Assertions.assertEquals(List.of("&cShop", "b", "", ""), session.editable());
        Assertions.assertEquals(ORIGINAL, session.original());
        Assertions.assertFalse(session.waxRemoved());
    }

    @Test
    void openingABlockThatIsNotASignIsGone() {
        Assertions.assertInstanceOf(OpenResult.SignGone.class, this.sessions.open(PLAYER, OTHER, SignFace.FRONT, false));
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void aWaxedSignIsRefusedWithoutTheBypass() {
        this.world.signs.get(POSITION).waxed = true;

        Assertions.assertInstanceOf(OpenResult.WaxedForbidden.class,
                this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void withTheBypassTheWaxIsRemovedForTheSession() {
        this.world.signs.get(POSITION).waxed = true;

        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, true);

        Assertions.assertEquals(List.of("wax-off", "preview", "open"), this.world.calls);
        Assertions.assertTrue(this.store.session(PLAYER).orElseThrow().waxRemoved());
    }

    @Test
    void whenTheEditorCannotOpenTheSessionEndsWithItsCleanUp() {
        this.world.signs.get(POSITION).waxed = true;
        this.world.editorOpens = false;

        OpenResult result = this.sessions.open(PLAYER, POSITION, SignFace.FRONT, true);

        Assertions.assertInstanceOf(OpenResult.Failed.class, result);
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
        Assertions.assertEquals(List.of("wax-off", "preview", "open", "real", "wax-on"), this.world.calls);
    }

    @Test
    void whenAnotherPluginCancelsTheOpeningTheSessionEnds() {
        this.world.duringOpen = () -> this.sessions.openingCancelled(PLAYER, POSITION);

        Assertions.assertInstanceOf(OpenResult.Failed.class, this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false));
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void anOpenEventRaisedByThePluginsOwnOpeningDoesNotReplaceTheSession() {
        this.world.signs.get(POSITION).waxed = true;
        this.world.duringOpen = () -> this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        OpenResult result = this.sessions.open(PLAYER, POSITION, SignFace.FRONT, true);

        Assertions.assertInstanceOf(OpenResult.Opened.class, result);
        Assertions.assertTrue(this.store.session(PLAYER).orElseThrow().waxRemoved());
        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertEquals(List.of("wax-off", "preview", "open"), this.world.calls);
    }

    @Test
    void aCancelledOpeningOfAnotherSignLeavesTheSessionAlone() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);

        this.sessions.openingCancelled(PLAYER, OTHER);

        Assertions.assertTrue(this.store.session(PLAYER).isPresent());
    }

    @Test
    void theGameOpeningTheEditorStartsASessionWithoutOpeningItAgain() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        Assertions.assertEquals(List.of("preview"), this.world.calls);
        Assertions.assertTrue(this.store.session(PLAYER).isPresent());
    }

    @Test
    void theGameOpeningTheEditorOnABlockThatIsNotASignStartsNothing() {
        this.sessions.startFromGame(PLAYER, OTHER, SignFace.FRONT);

        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void aNewSessionEndsTheOldOneWithItsCleanUp() {
        this.world.place(OTHER, "x").waxed = true;
        this.sessions.open(PLAYER, OTHER, SignFace.FRONT, true);

        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        Assertions.assertTrue(this.world.isWaxed(OTHER));
        Assertions.assertEquals(POSITION, this.store.session(PLAYER).orElseThrow().position());
        Assertions.assertTrue(this.world.calls.contains("real"));
    }

    @Test
    void startingASessionDropsAPendingAction() {
        this.store.setPending(PLAYER, new PendingAction.Wax());

        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        Assertions.assertTrue(this.store.pending(PLAYER).isEmpty());
    }

    @Test
    void linesThePlayerDidNotTouchKeepTheirOriginalComponent() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);

        List<Component> converted = submit("&cShop", "&aNew", "", "");

        Assertions.assertEquals(List.of(RICH, NEW, Component.empty(), Component.empty()), converted);
        Assertions.assertEquals(converted, this.store.session(PLAYER).orElseThrow().staged());
    }

    @Test
    void aSubmissionWithoutASessionIsNotTheirs() {
        Assertions.assertTrue(this.sessions.convert(PLAYER, POSITION, SignFace.FRONT, List.of("a", "", "", "")).isEmpty());
        Assertions.assertTrue(this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, false, ORIGINAL).isEmpty());
    }

    @Test
    void aSubmissionForAnotherSignOrSideIsNotTheirs() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);

        Assertions.assertTrue(this.sessions.convert(PLAYER, OTHER, SignFace.FRONT, List.of("a", "", "", "")).isEmpty());
        Assertions.assertTrue(this.sessions.convert(PLAYER, POSITION, SignFace.BACK, List.of("a", "", "", "")).isEmpty());
        Assertions.assertTrue(this.sessions.finish(PLAYER, OTHER, SignFace.FRONT, false, ORIGINAL).isEmpty());
        Assertions.assertTrue(this.store.session(PLAYER).isPresent());
    }

    @Test
    void thePipelinesOwnEventIsNeverTreatedAsASubmission() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);
        List<Boolean> treatedAsSubmission = new ArrayList<>();
        this.world.signChange = staged -> {
            treatedAsSubmission.add(this.sessions.convert(PLAYER, POSITION, SignFace.FRONT, List.of("a", "", "", "")).isPresent());
            treatedAsSubmission.add(this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, false, staged).isPresent());
            return Optional.of(staged);
        };

        this.service.apply(new EditRequest(PLAYER, POSITION, SignFace.FRONT, Map.of(3, Component.text("z")), false, true));

        Assertions.assertEquals(List.of(false, false), treatedAsSubmission);
        Assertions.assertTrue(this.store.session(PLAYER).isPresent());
    }

    @Test
    void aSubmittedChangeIsReportedAndRecordedInHistory() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);
        List<Component> converted = submit("&cShop", "&aNew", "", "");

        EditResult result = this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, false, converted).orElseThrow();

        Assertions.assertEquals(new EditResult.Changed(ORIGINAL, converted, converted), result);
        Assertions.assertEquals(new HistoryEntry(POSITION, SignFace.FRONT, Map.of(1, NEW), ORIGINAL),
                this.history.nextUndo(PLAYER).orElseThrow());
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void aSubmissionThatChangesNothingIsUnchangedAndNotRecorded() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);
        List<Component> converted = submit("&cShop", "b", "", "");

        EditResult result = this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, false, converted).orElseThrow();

        Assertions.assertEquals(new EditResult.Unchanged(ORIGINAL), result);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void aCancelledSubmissionIsForbiddenAndTheRealSignIsSentAgain() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);
        List<Component> converted = submit("x", "", "", "");

        EditResult result = this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, true, converted).orElseThrow();

        Assertions.assertInstanceOf(EditResult.Forbidden.class, result);
        Assertions.assertEquals("real", this.world.calls.getLast());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void linesAlteredByAnotherPluginAreReportedAsModified() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);
        submit("x", "b", "", "");
        List<Component> censored = FakeSignAccess.lines("***", "b");

        EditResult result = this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, false, censored).orElseThrow();

        Assertions.assertTrue(Assertions.assertInstanceOf(EditResult.Changed.class, result).modifiedByAnotherPlugin());
    }

    @Test
    void aSubmissionPutBackByAnotherPluginIsReverted() {
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);
        submit("x", "b", "", "");

        EditResult result = this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, false, ORIGINAL).orElseThrow();

        Assertions.assertInstanceOf(EditResult.Reverted.class, result);
    }

    @Test
    void waxIsPutBackAfterASubmissionWhetherAllowedOrCancelled() {
        this.world.signs.get(POSITION).waxed = true;
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, true);
        this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, false, submit("x", "", "", ""));
        Assertions.assertTrue(this.world.isWaxed(POSITION));

        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, true);
        this.sessions.finish(PLAYER, POSITION, SignFace.FRONT, true, submit("y", "", "", ""));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void endingASessionSendsTheRealSignAndPutsTheWaxBack() {
        this.world.signs.get(POSITION).waxed = true;
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, true);

        Assertions.assertTrue(this.sessions.end(PLAYER));
        Assertions.assertEquals(List.of("wax-off", "preview", "open", "real", "wax-on"), this.world.calls);
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void endingWithNoSessionDoesNothing() {
        Assertions.assertFalse(this.sessions.end(PLAYER));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void endAllEndsEveryPlayersSession() {
        UUID second = UUID.randomUUID();
        this.world.place(OTHER, "x");
        this.sessions.open(PLAYER, POSITION, SignFace.FRONT, false);
        this.sessions.open(second, OTHER, SignFace.FRONT, false);

        this.sessions.endAll();

        Assertions.assertTrue(this.store.playersWithSessions().isEmpty());
    }
}
```

- [ ] Add stubs: the records, sealed interfaces and `PendingActions` in full (two `HashMap`s); `EditorSessions` methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.editor.EditorSessionsTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `EditorSessions`:
  - A private `begin(player, position, face, waxRemoved)`: `end(player)`; `store.takePending(player)` (TGT-4); read the lines (null: return null); compute `editable` with `SignTextFormat.toEditable` per line; store the session; `access.sendPreview(player, position, face, editable as Component.text)`; return the session.
  - `open`: `end(player)` first. Read the lines; null: `SignGone`. Waxed without bypass: `WaxedForbidden`. Waxed with bypass: `access.setWaxed(position, false)` and remember it. `begin(...)`. Then `access.openEditor(...)`. If it returns false, or the session is no longer in the store (another plugin cancelled the opening, P-3): `end(player)` when it is still there, and when the session is already gone but wax was removed, put the wax back; return `Failed`. Otherwise `Opened`.
  - `open` sets a private `opening` flag around `access.openEditor` and clears it in a `finally`.
  - `startFromGame`: return at once while `opening` is set (P-3). Otherwise `begin(player, position, face, false)`.
  - `openingCancelled`: when the player's session is for that position, `end(player)`.
  - A private `matching(player, position, face)`: empty when `pipelineRunning` is true, when there is no session, or when its position or face differ (EDIT-13).
  - `convert`: for a matching session, line `i` is `original.get(i)` when `submitted.get(i).equals(editable.get(i))`, otherwise `SignTextFormat.toComponent(submitted.get(i))` (EDIT-7). Store the session `withStaged(lines)` and return the lines.
  - `finish`: for a matching session, `store.takeSession(player)` (EDIT-9). On the main-thread executor: put the wax back when `waxRemoved`, and when `cancelled`, `access.sendRealSign` (P-8). Then:
    - `cancelled`: `Forbidden` (EDIT-10).
    - `staged` = the session's staged lines, or `finalLines` when the early handler never ran. `before` = `original`, `after` = `finalLines`.
    - `before.equals(after)`: `Unchanged(after)` when `staged.equals(after)`, otherwise `Reverted`.
    - Otherwise build the staged map from each index where `staged` differs from `before`; when it is not empty, push `new HistoryEntry(position, face, map, before)`. Return `Changed(before, staged, after)` (EDIT-11).
  - `end`: `store.takeSession(player)`; none: false. `access.sendRealSign(player, position)`; when `waxRemoved`, `access.setWaxed(position, true)`; true (EDIT-12).
  - `endAll`: `end` for each of `store.playersWithSessions()`.
- [ ] Run the same command and expect PASS, 25 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: add the pending store and editor sessions`.

---

## Task 13: Replies

**Covers:** OUT-1 to OUT-3, the report of section 8.2, MSG-6, MSG-7, MSG-8, the reply column of section 17.

**Files:**
- Create: `message/SignReplies.java`
- Test: `message/SignRepliesTest.java`

**Interfaces:**

```java
/** Turns each result case into its message. The only class that pairs results with message keys. */
public final class SignReplies {
    public SignReplies(@NotNull MessageContainer messages);
    public @NotNull Component message(@NotNull String key);
    public @NotNull List<Component> edit(@NotNull EditResult result);
    public @NotNull List<Component> history(@NotNull HistoryResult result);
    public @NotNull Component wax(@NotNull WaxResult result);
    public @NotNull List<Component> copied(@NotNull CopyResult result);
    public @NotNull List<Component> cut(@NotNull CutResult result);
    /** Opened has no reply: the editor itself is the feedback. */
    public @NotNull List<Component> open(@NotNull OpenResult result);
    public @NotNull Component actionName(@NotNull PendingAction action);
    /** @param waiting the name of the pending action or open session, or null for none */
    public @NotNull List<Component> status(int undos, int redos, @Nullable Component waiting,
                                           @NotNull Map<Integer, Component> clipboard);
    public @NotNull Component selectionError(@NotNull LineSelectionException error);
    public @NotNull List<Component> help(@NotNull HelpPages.Page page);
    public @NotNull Component version(@NotNull String version);
}
```

Steps:

- [ ] Write the failing test:

```java
class SignRepliesTest {

    private final MessageContainer messages = TestFiles.shippedMessages();
    private final SignReplies replies = new SignReplies(this.messages);

    private Component key(String key) {
        return this.messages.messageFor(key);
    }

    private Component line(String key, int number, Component text) {
        return this.messages.messageFor(key, MessageContainer.value("number", String.valueOf(number)),
                MessageContainer.markup("text", text));
    }

    private Component unset(int number) {
        return this.messages.messageFor(MessageKeys.EDIT_LINE_UNSET, MessageContainer.value("number", String.valueOf(number)));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void aChangeIsReportedBeforeAndAfterWithItsChangedLinesMarked() {
        EditResult.Changed changed = new EditResult.Changed(FakeSignAccess.lines("a", "b"),
                FakeSignAccess.lines("a", "X"), FakeSignAccess.lines("a", "X"));

        Assertions.assertEquals(List.of(
                key(MessageKeys.EDIT_BEFORE_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")),
                line(MessageKeys.EDIT_LINE_CHANGED_BEFORE, 2, Component.text("b")),
                line(MessageKeys.EDIT_LINE, 3, Component.empty()),
                line(MessageKeys.EDIT_LINE, 4, Component.empty()),
                key(MessageKeys.EDIT_AFTER_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")),
                line(MessageKeys.EDIT_LINE_CHANGED_AFTER, 2, Component.text("X")),
                line(MessageKeys.EDIT_LINE, 3, Component.empty()),
                line(MessageKeys.EDIT_LINE, 4, Component.empty())), this.replies.edit(changed));
    }

    @Test
    void aResultAlteredByAnotherPluginUsesTheModifiedHeader() {
        EditResult.Changed changed = new EditResult.Changed(FakeSignAccess.lines("a"),
                FakeSignAccess.lines("X"), FakeSignAccess.lines("***"));

        Assertions.assertEquals(key(MessageKeys.EDIT_AFTER_HEADER_MODIFIED), this.replies.edit(changed).get(5));
    }

    @Test
    void everyOtherEditOutcomeHasOneMessage() {
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_UNCHANGED)),
                this.replies.edit(new EditResult.Unchanged(FakeSignAccess.lines("a"))));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_FORBIDDEN)), this.replies.edit(new EditResult.Forbidden()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_FORBIDDEN)), this.replies.edit(new EditResult.Reverted()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)), this.replies.edit(new EditResult.SignGone()));
        Assertions.assertEquals(List.of(key(MessageKeys.WAX_FORBIDDEN_WAXED)),
                this.replies.edit(new EditResult.WaxedForbidden()));
    }

    @Test
    void historyOutcomesHaveTheirMessages() {
        Assertions.assertEquals(List.of(key(MessageKeys.HISTORY_NOTHING_TO_UNDO)),
                this.replies.history(new HistoryResult.NothingToUndo()));
        Assertions.assertEquals(List.of(key(MessageKeys.HISTORY_NOTHING_TO_REDO)),
                this.replies.history(new HistoryResult.NothingToRedo()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)),
                this.replies.history(new HistoryResult.Applied(new EditResult.SignGone())));
    }

    @Test
    void waxOutcomesHaveTheirMessages() {
        Assertions.assertEquals(key(MessageKeys.WAX_APPLIED), this.replies.wax(new WaxResult.Applied()));
        Assertions.assertEquals(key(MessageKeys.WAX_REMOVED), this.replies.wax(new WaxResult.Removed()));
        Assertions.assertEquals(key(MessageKeys.EDIT_UNCHANGED), this.replies.wax(new WaxResult.Unchanged()));
        Assertions.assertEquals(key(MessageKeys.EDIT_SIGN_GONE), this.replies.wax(new WaxResult.SignGone()));
    }

    @Test
    void aCopyListsFourLinesAndMarksTheOnesNotCopied() {
        CopyResult copied = new CopyResult.Copied(Map.of(0, Component.text("a"), 2, Component.empty()));

        Assertions.assertEquals(List.of(key(MessageKeys.CLIPBOARD_COPIED_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")), unset(2),
                line(MessageKeys.EDIT_LINE, 3, Component.empty()), unset(4)), this.replies.copied(copied));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)), this.replies.copied(new CopyResult.SignGone()));
    }

    @Test
    void aCutListsTheClipboardAndAnyLinesThatWereNotBlanked() {
        CutResult clean = new CutResult.Cut(Map.of(0, Component.text("a")), Map.of());
        CutResult partial = new CutResult.Cut(Map.of(0, Component.text("a")), Map.of(0, Component.text("kept")));

        Assertions.assertEquals(List.of(key(MessageKeys.CLIPBOARD_CUT_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")), unset(2), unset(3), unset(4)), this.replies.cut(clean));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_AFTER_HEADER_MODIFIED),
                line(MessageKeys.EDIT_LINE, 1, Component.text("kept"))), this.replies.cut(partial).subList(5, 7));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_FORBIDDEN)),
                this.replies.cut(new CutResult.Rejected(new EditResult.Forbidden())));
    }

    @Test
    void openingTheEditorRepliesOnlyWhenItDidNotOpen() {
        Assertions.assertTrue(this.replies.open(new OpenResult.Opened()).isEmpty());
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)), this.replies.open(new OpenResult.SignGone()));
        Assertions.assertEquals(List.of(key(MessageKeys.WAX_FORBIDDEN_WAXED)),
                this.replies.open(new OpenResult.WaxedForbidden()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_EDITOR_FAILED)), this.replies.open(new OpenResult.Failed()));
    }

    @Test
    void everyPendingActionHasItsName() {
        LineSelection all = LineSelection.all();
        Assertions.assertEquals(key(MessageKeys.ACTION_COPY), this.replies.actionName(new PendingAction.Copy(all)));
        Assertions.assertEquals(key(MessageKeys.ACTION_CUT), this.replies.actionName(new PendingAction.Cut(all, false)));
        Assertions.assertEquals(key(MessageKeys.ACTION_PASTE), this.replies.actionName(new PendingAction.Paste(Map.of(), false)));
        Assertions.assertEquals(key(MessageKeys.ACTION_CHANGE_TEXT),
                this.replies.actionName(new PendingAction.ChangeText(Map.of(), false)));
        Assertions.assertEquals(key(MessageKeys.ACTION_OPEN_EDITOR), this.replies.actionName(new PendingAction.OpenEditor(false)));
        Assertions.assertEquals(key(MessageKeys.ACTION_WAX), this.replies.actionName(new PendingAction.Wax()));
        Assertions.assertEquals(key(MessageKeys.ACTION_UNWAX), this.replies.actionName(new PendingAction.Unwax()));
    }

    @Test
    void statusWithNothingWaitingAndAnEmptyClipboardIsThreeLines() {
        Assertions.assertEquals(List.of(
                this.messages.messageFor(MessageKeys.STATUS_HISTORY, MessageContainer.value("undos", "2"),
                        MessageContainer.value("redos", "1")),
                key(MessageKeys.STATUS_PENDING_NONE),
                key(MessageKeys.STATUS_CLIPBOARD_EMPTY)), this.replies.status(2, 1, null, Map.of()));
    }

    @Test
    void statusWithAWaitingActionAndAClipboardListsBoth() {
        Component name = key(MessageKeys.ACTION_WAX);

        List<Component> status = this.replies.status(0, 0, name, Map.of(3, Component.text("d")));

        Assertions.assertEquals(List.of(
                this.messages.messageFor(MessageKeys.STATUS_HISTORY, MessageContainer.value("undos", "0"),
                        MessageContainer.value("redos", "0")),
                this.messages.messageFor(MessageKeys.STATUS_PENDING, MessageContainer.markup("action", name)),
                key(MessageKeys.STATUS_PENDING_HINT),
                key(MessageKeys.STATUS_CLIPBOARD_HEADER),
                unset(1), unset(2), unset(3), line(MessageKeys.EDIT_LINE, 4, Component.text("d"))), status);
    }

    @Test
    void selectionErrorsCarryTheirValues() {
        Assertions.assertTrue(plain(this.replies.selectionError(error("1-a"))).contains("'a'"));
        Assertions.assertTrue(plain(this.replies.selectionError(error("7"))).contains("from 1 to 4, but you typed 7"));
        Assertions.assertTrue(plain(this.replies.selectionError(error("3-1"))).contains("3-1"));
        Assertions.assertTrue(plain(this.replies.selectionError(error("1-2-3"))).contains("'1-2-3'"));
    }

    @Test
    void helpShowsANumberedHeaderOnlyWhenThereIsMoreThanOnePage() {
        List<HelpPages.HelpEntry> one = List.of(HelpPages.ENTRIES.getFirst());

        Assertions.assertEquals(List.of(key(MessageKeys.HELP_HEADER_SINGLE), key(MessageKeys.HELP_USAGE_HELP)),
                this.replies.help(new HelpPages.Page(one, 1, 1)));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HELP_HEADER, MessageContainer.value("page", "2"),
                MessageContainer.value("pages", "3")), this.replies.help(new HelpPages.Page(one, 2, 3)).getFirst());
    }

    @Test
    void theVersionIsInsertedAsText() {
        Assertions.assertTrue(plain(this.replies.version("1.2.3")).contains("1.2.3"));
    }

    @Test
    void typedTextIsNeverParsedAsMarkupAndSignLinesKeepTheirFormatting() {
        Component red = Component.text("hi", NamedTextColor.RED);
        List<Component> report = this.replies.copied(new CopyResult.Copied(Map.of(0, red, 1, Component.text("<red>raw"))));

        Assertions.assertEquals(line(MessageKeys.EDIT_LINE, 1, red), report.get(1));
        Assertions.assertTrue(plain(report.get(2)).contains("<red>raw"));
        Assertions.assertTrue(plain(this.replies.selectionError(error("<b>"))).contains("<b>"));
    }

    private static LineSelectionException error(String input) {
        return Assertions.assertThrows(LineSelectionException.class, () -> LineSelectionParser.parse(input));
    }
}
```

- [ ] Add a stub whose methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.message.SignRepliesTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement. Every method that takes a sealed type uses an exhaustive `switch` with no `default` branch, so a new case fails to compile until it has a reply (PLAT-9):
  - A private `line(key, index, text)`: `messageFor(key, value("number", index + 1), markup("text", text))` (MSG-7).
  - A private `clipboardLines(map)`: for index 0 to 3, `EDIT_LINE` when the map holds it, otherwise `EDIT_LINE_UNSET` (OUT-3).
  - `edit`: `Changed` gives the before header, four lines (`EDIT_LINE_CHANGED_BEFORE` where `before` and `after` differ at that index, otherwise `EDIT_LINE`), the after header (`EDIT_AFTER_HEADER_MODIFIED` when `modifiedByAnotherPlugin()`), and four lines (`EDIT_LINE_CHANGED_AFTER` where they differ). `Unchanged`: `EDIT_UNCHANGED`. `Forbidden` and `Reverted`: `EDIT_FORBIDDEN`. `SignGone`: `EDIT_SIGN_GONE`. `WaxedForbidden`: `WAX_FORBIDDEN_WAXED`.
  - `history`: the two "nothing" keys, or `edit(applied.result())`.
  - `wax`: `WAX_APPLIED`, `WAX_REMOVED`, `EDIT_UNCHANGED`, `EDIT_SIGN_GONE`.
  - `copied`: `CLIPBOARD_COPIED_HEADER` plus `clipboardLines`; or `EDIT_SIGN_GONE`.
  - `cut`: `Cut` gives `CLIPBOARD_CUT_HEADER` plus `clipboardLines`; when `notEmptied` is not empty, also `EDIT_AFTER_HEADER_MODIFIED` and one `EDIT_LINE` per entry in index order (CLIP-8). `Rejected` gives `edit(result)`.
  - `open`: nothing, `EDIT_SIGN_GONE`, `WAX_FORBIDDEN_WAXED`, `EDIT_EDITOR_FAILED`.
  - `status`: `STATUS_HISTORY`; then `STATUS_PENDING` with `markup("action", waiting)` and `STATUS_PENDING_HINT`, or `STATUS_PENDING_NONE`; then `STATUS_CLIPBOARD_HEADER` plus `clipboardLines`, or `STATUS_CLIPBOARD_EMPTY` for an empty map.
  - `selectionError`: by kind. `NOT_A_NUMBER` and `MALFORMED_RANGE` take `value("input", error.input())`. `OUT_OF_RANGE` takes `min`, `max` (from `LineSelection.MIN` and `MAX`) and `input`. `REVERSED_RANGE` takes `low` and `high`. All through `MessageContainer.value` (MSG-6).
  - `help`: `HELP_HEADER_SINGLE` when `count` is 1, otherwise `HELP_HEADER` with `page` and `pages`; then one message per entry.
- [ ] Run the same command and expect PASS, 15 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: map every result to its message`.

---

## Task 14: Running and storing actions

**Covers:** TGT-3, TGT-4, TGT-5, TGT-8 to TGT-11, CLIP-9, CLIP-10, CLIP-11, CAN-1, CAN-2, STA-1 to STA-3, SET-1 to SET-4, CLR-1, CLR-2, WAX-1.

**Files:**
- Create: `target/SignTarget.java`, `target/SignTargeter.java`, `target/SignActions.java`
- Test: `target/SignActionsTest.java`, and the fakes `target/FakeSignTargeter.java`, `RecordingAudience.java`

**Interfaces:**

```java
public record SignTarget(@NotNull SignPosition position, @NotNull SignFace face) { }

public interface SignTargeter {
    /** TGT-1, TGT-2: the sign on the player's line of sight within 20 blocks, with the side facing them. */
    @NotNull Optional<SignTarget> inView(@NotNull UUID player);
    /** SIDE-1: the side of that sign facing the player. */
    @NotNull SignFace facing(@NotNull UUID player, @NotNull SignPosition position);
}

/** Runs an action on the sign in view, or stores it until a right-click. Sends every reply. Main thread only. */
public final class SignActions {
    public SignActions(@NotNull SignTargeter targeter, @NotNull PendingActions store, @NotNull SignEditService service,
                       @NotNull Clipboards clipboards, @NotNull EditorSessions sessions, @NotNull SignHistory history,
                       @NotNull SignReplies replies, @NotNull Function<UUID, Audience> audiences);

    /** Section 7.2: act on the sign in view, or wait for a right-click. */
    public void request(@NotNull UUID player, @NotNull PendingAction action);
    public boolean hasPending(@NotNull UUID player);
    /** TGT-8. @return false when the player had nothing pending, so the click is not the plugin's business */
    public boolean completePending(@NotNull UUID player, @NotNull SignPosition position);
    public void paste(@NotNull UUID player, boolean mayBypassWax);   // CLIP-9: the empty check comes before targeting
    public void undo(@NotNull UUID player, boolean mayBypassWax);
    public void redo(@NotNull UUID player, boolean mayBypassWax);
    public void cancel(@NotNull UUID player);
    public void status(@NotNull UUID player);
    /** Reports a sign editor submission (EDIT-10, EDIT-11). */
    public void reportSubmission(@NotNull UUID player, @NotNull EditResult result);
    /** TGT-11: ends everything and forgets the player. Sends nothing. */
    public void forget(@NotNull UUID player);
    /** Disable: ends every session with its clean-up. */
    public void endAll();
}
```

Test-tree fakes:

```java
public final class FakeSignTargeter implements SignTargeter {
    public @Nullable SignTarget inView;
    public @NotNull SignFace facing = SignFace.FRONT;

    @Override
    public @NotNull Optional<SignTarget> inView(@NotNull UUID player) {
        return Optional.ofNullable(this.inView);
    }

    @Override
    public @NotNull SignFace facing(@NotNull UUID player, @NotNull SignPosition position) {
        return this.facing;
    }
}

/** Records what it was sent. */
public final class RecordingAudience implements Audience {
    public final List<Component> received = new ArrayList<>();

    @Override
    public void sendMessage(@NotNull Component message) {
        this.received.add(message);
    }
}
```

Steps:

- [ ] Write the failing test:

```java
class SignActionsTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 1, 65, 1);
    private static final SignTarget TARGET = new SignTarget(POSITION, SignFace.FRONT);

    private final FakeSignAccess world = new FakeSignAccess();
    private final FakeSignTargeter targeter = new FakeSignTargeter();
    private final RecordingAudience audience = new RecordingAudience();
    private final MessageContainer messages = TestFiles.shippedMessages();
    private final SignReplies replies = new SignReplies(this.messages);
    private final PendingActions store = new PendingActions();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);
    private final Clipboards clipboards = new Clipboards(this.world, this.service);
    private final EditorSessions sessions = new EditorSessions(this.world, this.store, this.history,
            this.service::isApplying, Runnable::run);
    private final SignActions actions = new SignActions(this.targeter, this.store, this.service, this.clipboards,
            this.sessions, this.history, this.replies, id -> id.equals(PLAYER) ? this.audience : null);

    private Component key(String key) {
        return this.messages.messageFor(key);
    }

    private static PendingAction setLine(int index, String text) {
        return new PendingAction.ChangeText(Map.of(index, Component.text(text)), false);
    }

    private List<Component> front() {
        return this.world.readLines(POSITION, SignFace.FRONT);
    }

    @Test
    void lookingAtASignAppliesTheActionAtOnce() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;

        this.actions.request(PLAYER, setLine(0, "X"));

        Assertions.assertEquals(FakeSignAccess.lines("X"), front());
        Assertions.assertEquals(key(MessageKeys.EDIT_BEFORE_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(10, this.audience.received.size());
        Assertions.assertFalse(this.actions.hasPending(PLAYER));
    }

    @Test
    void notLookingAtASignStoresTheActionAndAsksForARightClick() {
        this.world.place(POSITION, "a");

        this.actions.request(PLAYER, setLine(0, "X"));

        Assertions.assertEquals(FakeSignAccess.lines("a"), front());
        Assertions.assertEquals(List.of(key(MessageKeys.TARGET_RIGHT_CLICK_SIGN)), this.audience.received);
        Assertions.assertTrue(this.actions.hasPending(PLAYER));
    }

    @Test
    void aRightClickAppliesThePendingActionToTheSideFacingThePlayer() {
        this.world.place(POSITION, "a");
        this.targeter.facing = SignFace.BACK;
        this.actions.request(PLAYER, setLine(0, "X"));

        Assertions.assertTrue(this.actions.completePending(PLAYER, POSITION));

        Assertions.assertEquals(FakeSignAccess.lines("X"), this.world.readLines(POSITION, SignFace.BACK));
        Assertions.assertEquals(FakeSignAccess.lines("a"), front());
        Assertions.assertFalse(this.actions.hasPending(PLAYER));
    }

    @Test
    void aRightClickWithNothingPendingIsNotThePluginsBusiness() {
        this.world.place(POSITION, "a");

        Assertions.assertFalse(this.actions.completePending(PLAYER, POSITION));
        Assertions.assertTrue(this.world.calls.isEmpty());
        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void aNewPendingActionReplacesTheOldOne() {
        this.world.place(POSITION, "a");
        this.actions.request(PLAYER, setLine(0, "first"));
        this.actions.request(PLAYER, setLine(0, "second"));

        this.actions.completePending(PLAYER, POSITION);

        Assertions.assertEquals(FakeSignAccess.lines("second"), front());
    }

    @Test
    void aNewPendingActionEndsAnOpenEditorSessionWithItsCleanUp() {
        this.world.place(POSITION, "a");
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        this.actions.request(PLAYER, new PendingAction.Wax());

        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
        Assertions.assertEquals("real", this.world.calls.getLast());
    }

    @Test
    void clearingStagesEmptyLines() {
        this.world.place(POSITION, "a", "b", "c", "d");
        this.targeter.inView = TARGET;
        Map<Integer, Component> all = Map.of(0, Component.empty(), 1, Component.empty(), 2, Component.empty(), 3, Component.empty());

        this.actions.request(PLAYER, new PendingAction.ChangeText(all, false));

        Assertions.assertEquals(FakeSignAccess.lines(), front());
    }

    @Test
    void copyFillsTheClipboardAndListsIt() {
        this.world.place(POSITION, "a", "b");
        this.targeter.inView = TARGET;

        this.actions.request(PLAYER, new PendingAction.Copy(LineSelection.all()));

        Assertions.assertEquals(4, this.clipboards.contents(PLAYER).size());
        Assertions.assertEquals(key(MessageKeys.CLIPBOARD_COPIED_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(5, this.audience.received.size());
    }

    @Test
    void cutBlanksTheLinesAndPrintsNoBeforeAndAfterReport() {
        this.world.place(POSITION, "a", "b");
        this.targeter.inView = TARGET;

        this.actions.request(PLAYER, new PendingAction.Cut(LineSelection.all(), false));

        Assertions.assertEquals(FakeSignAccess.lines(), front());
        Assertions.assertEquals(key(MessageKeys.CLIPBOARD_CUT_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(5, this.audience.received.size());
    }

    @Test
    void pasteWithAnEmptyClipboardRepliesAtOnceAndStoresNothing() {
        this.actions.paste(PLAYER, false);

        Assertions.assertEquals(List.of(key(MessageKeys.CLIPBOARD_EMPTY)), this.audience.received);
        Assertions.assertFalse(this.actions.hasPending(PLAYER));
    }

    @Test
    void pasteWritesTheCopiedLinesLeavesTheOthersAndKeepsTheClipboard() {
        SignPosition source = new SignPosition(POSITION.world(), 50, 65, 50);
        this.world.place(source, "one", "two", "three");
        this.clipboards.copy(PLAYER, source, SignFace.FRONT, new LineSelection(new TreeSet<>(List.of(1, 3))));
        this.world.place(POSITION, "a", "b", "c", "d");
        this.targeter.inView = TARGET;

        this.actions.paste(PLAYER, false);
        this.actions.paste(PLAYER, false);

        Assertions.assertEquals(FakeSignAccess.lines("one", "b", "three", "d"), front());
        Assertions.assertEquals(2, this.clipboards.contents(PLAYER).size());
    }

    @Test
    void pasteWaitsForARightClickWhenNoSignIsInView() {
        this.world.place(POSITION, "one");
        this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, LineSelection.all());

        this.actions.paste(PLAYER, false);

        Assertions.assertInstanceOf(PendingAction.Paste.class, this.store.pending(PLAYER).orElseThrow());
    }

    @Test
    void undoAndRedoNeedNoTargetAndReportTheEdit() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;
        this.actions.request(PLAYER, setLine(0, "X"));
        this.targeter.inView = null;
        this.audience.received.clear();

        this.actions.undo(PLAYER, false);
        Assertions.assertEquals(FakeSignAccess.lines("a"), front());
        this.actions.redo(PLAYER, false);
        Assertions.assertEquals(FakeSignAccess.lines("X"), front());
        Assertions.assertEquals(20, this.audience.received.size());
    }

    @Test
    void undoWithNoHistorySaysSo() {
        this.actions.undo(PLAYER, false);
        this.actions.redo(PLAYER, false);

        Assertions.assertEquals(List.of(key(MessageKeys.HISTORY_NOTHING_TO_UNDO), key(MessageKeys.HISTORY_NOTHING_TO_REDO)),
                this.audience.received);
    }

    @Test
    void waxAndUnwaxReportTheirOutcome() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;

        this.actions.request(PLAYER, new PendingAction.Wax());
        this.actions.request(PLAYER, new PendingAction.Wax());
        this.actions.request(PLAYER, new PendingAction.Unwax());

        Assertions.assertEquals(List.of(key(MessageKeys.WAX_APPLIED), key(MessageKeys.EDIT_UNCHANGED),
                key(MessageKeys.WAX_REMOVED)), this.audience.received);
    }

    @Test
    void openingTheEditorStartsASessionAndSaysNothing() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;

        this.actions.request(PLAYER, new PendingAction.OpenEditor(false));

        Assertions.assertTrue(this.store.session(PLAYER).isPresent());
        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void anEditorThatCannotOpenIsReported() {
        this.world.place(POSITION, "a");
        this.world.editorOpens = false;
        this.targeter.inView = TARGET;

        this.actions.request(PLAYER, new PendingAction.OpenEditor(false));

        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_EDITOR_FAILED)), this.audience.received);
    }

    @Test
    void cancelEndsAPendingActionOrASession() {
        this.world.place(POSITION, "a");
        this.actions.request(PLAYER, new PendingAction.Wax());
        this.audience.received.clear();

        this.actions.cancel(PLAYER);
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);
        this.actions.cancel(PLAYER);
        this.actions.cancel(PLAYER);

        Assertions.assertEquals(List.of(key(MessageKeys.PENDING_CANCELLED), key(MessageKeys.PENDING_CANCELLED),
                key(MessageKeys.PENDING_NONE_TO_CANCEL)), this.audience.received);
        Assertions.assertFalse(this.actions.hasPending(PLAYER));
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void statusShowsHistoryTheWaitingActionAndTheClipboard() {
        this.world.place(POSITION, "a");
        this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, LineSelection.all());
        this.actions.request(PLAYER, new PendingAction.Wax());
        this.audience.received.clear();

        this.actions.status(PLAYER);

        Assertions.assertEquals(this.replies.status(0, 0, key(MessageKeys.ACTION_WAX), this.clipboards.contents(PLAYER)),
                this.audience.received);
    }

    @Test
    void statusNamesAnOpenEditorSessionAsTheWaitingAction() {
        this.world.place(POSITION, "a");
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        this.actions.status(PLAYER);

        Assertions.assertEquals(this.replies.status(0, 0, key(MessageKeys.ACTION_OPEN_EDITOR), Map.of()),
                this.audience.received);
    }

    @Test
    void aSubmissionIsReportedLikeAnyEdit() {
        this.actions.reportSubmission(PLAYER, new EditResult.Forbidden());

        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_FORBIDDEN)), this.audience.received);
    }

    @Test
    void forgettingAPlayerEndsEverythingAndSendsNothing() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;
        this.actions.request(PLAYER, setLine(0, "X"));
        this.clipboards.copy(PLAYER, POSITION, SignFace.FRONT, LineSelection.all());
        this.targeter.inView = null;
        this.actions.request(PLAYER, new PendingAction.Wax());
        this.audience.received.clear();

        this.actions.forget(PLAYER);

        Assertions.assertFalse(this.actions.hasPending(PLAYER));
        Assertions.assertTrue(this.clipboards.contents(PLAYER).isEmpty());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void aPlayerWhoIsNoLongerOnlineGetsNoReplyAndNoError() {
        UUID gone = UUID.randomUUID();

        Assertions.assertDoesNotThrow(() -> this.actions.request(gone, new PendingAction.Wax()));
        Assertions.assertDoesNotThrow(() -> this.actions.status(gone));
    }
}
```

- [ ] Add stubs: the record, the interface and the two fakes in full; `SignActions` methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.target.SignActionsTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `SignActions`:
  - A private `send(player, components)`: look the audience up; null: do nothing; otherwise send each component.
  - A private `run(player, action, target)` with an exhaustive `switch`:
    - `Copy`: `replies.copied(clipboards.copy(...))`.
    - `Cut`: `replies.cut(clipboards.cut(...))`.
    - `Paste`: `replies.edit(service.apply(new EditRequest(player, position, face, paste.lines(), paste.mayBypassWax(), true)))`.
    - `ChangeText`: the same with its staged map.
    - `OpenEditor`: `replies.open(sessions.open(player, position, face, mayBypassWax))`.
    - `Wax` and `Unwax`: `replies.wax(service.setWax(position, true or false))`.
  - `request`: `targeter.inView(player)`. Present: `run`. Empty: `sessions.end(player)`, `store.setPending(player, action)`, send `TARGET_RIGHT_CLICK_SIGN` (TGT-3, TGT-4). A pending action has no timer (TGT-5).
  - `completePending`: `store.takePending(player)`; empty: false. Otherwise `run` with `new SignTarget(position, targeter.facing(player, position))` and return true. No permission is checked here (TGT-10).
  - `paste`: `clipboards.contents(player)` empty: send `CLIPBOARD_EMPTY`. Otherwise `request(player, new PendingAction.Paste(contents, mayBypassWax))`.
  - `undo`, `redo`: send `replies.history(service.undo or redo(...))`.
  - `cancel`: `hadPending = store.takePending(player).isPresent()`, `hadSession = sessions.end(player)`. Send `PENDING_CANCELLED` when either is true, otherwise `PENDING_NONE_TO_CANCEL`.
  - `status`: `waiting` is the pending action's name; if none and a session is open, the `ACTION_OPEN_EDITOR` message; otherwise null. Send `replies.status(history.undoCount, history.redoCount, waiting, clipboards.contents)`.
  - `reportSubmission`: send `replies.edit(result)`.
  - `forget`: `store.takePending`, `sessions.end`, `clipboards.forget`, `history.forget`.
  - `endAll`: `sessions.endAll()`.
- [ ] Run the same command and expect PASS, 23 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: run sign actions at once or on a right-click`.

---

## Task 15: Loading and reloading messages

**Covers:** RLD-1 to RLD-4, THR-2, THR-4, THR-5, THR-7 (the load itself).

**Files:**
- Create: `message/ReloadResult.java`, `message/MessageReloader.java`
- Test: `message/MessageReloaderTest.java`

**Interfaces:**

```java
public sealed interface ReloadResult {
    record Reloaded() implements ReloadResult { }
    /** The file could not be read or parsed. The previous messages are still in force. */
    record Failed() implements ReloadResult { }
}

public final class MessageReloader {
    public MessageReloader(@NotNull Path dataFolder, byte @NotNull [] bundled, @NotNull MessageContainer messages,
                           @NotNull Executor io, @NotNull Executor mainThread, @NotNull Logger logger);

    /** Enable: loads on the calling thread, because the plugin cannot run without its messages. */
    public void loadNow() throws IOException;

    /** Reads the file on the io executor and swaps the messages in on the main thread. Never completes exceptionally. */
    public @NotNull CompletableFuture<ReloadResult> reload();
}
```

Steps:

- [ ] Write the failing test:

```java
class MessageReloaderTest {

    @TempDir
    Path dataFolder;

    private final MessageContainer messages = new MessageContainer();
    private final List<String> threadsUsed = new ArrayList<>();
    private final List<LogRecord> logged = new ArrayList<>();
    private MessageReloader reloader;

    @BeforeEach
    void createTheReloader() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                MessageReloaderTest.this.logged.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Executor io = task -> {
            this.threadsUsed.add("io");
            task.run();
        };
        Executor mainThread = task -> {
            this.threadsUsed.add("main");
            task.run();
        };
        this.reloader = new MessageReloader(this.dataFolder, TestFiles.bundled(MessageFiles.FILE_NAME), this.messages,
                io, mainThread, logger);
    }

    private void operatorWrites(String yaml) throws IOException {
        Files.writeString(this.dataFolder.resolve("messages.yml"), yaml);
    }

    @Test
    void loadNowPutsTheShippedMessagesInForce() throws IOException {
        this.reloader.loadNow();

        Assertions.assertEquals(TestFiles.shippedMessages().miniMessageFormattedFor(MessageKeys.RELOAD_SUCCESS),
                this.messages.miniMessageFormattedFor(MessageKeys.RELOAD_SUCCESS));
        Assertions.assertTrue(this.threadsUsed.isEmpty());
    }

    @Test
    void loadNowFailsOnABrokenFile() throws IOException {
        operatorWrites("edit: [unclosed\n");

        Assertions.assertThrows(IOException.class, () -> this.reloader.loadNow());
    }

    @Test
    void aReloadReadsOffTheMainThreadAndSwapsOnIt() throws IOException {
        this.reloader.loadNow();
        operatorWrites("edit:\n  unchanged: '<red>Changed wording</red>'\n");

        ReloadResult result = this.reloader.reload().join();

        Assertions.assertInstanceOf(ReloadResult.Reloaded.class, result);
        Assertions.assertEquals("<red>Changed wording</red>", this.messages.miniMessageFormattedFor(MessageKeys.EDIT_UNCHANGED));
        Assertions.assertEquals(List.of("io", "main"), this.threadsUsed);
    }

    @Test
    void aBrokenFileKeepsThePreviousMessagesAndLogsTheCause() throws IOException {
        operatorWrites("edit:\n  unchanged: '<red>First wording</red>'\n");
        this.reloader.loadNow();
        operatorWrites("edit: [unclosed\n");

        ReloadResult result = this.reloader.reload().join();

        Assertions.assertInstanceOf(ReloadResult.Failed.class, result);
        Assertions.assertEquals("<red>First wording</red>", this.messages.miniMessageFormattedFor(MessageKeys.EDIT_UNCHANGED));
        Assertions.assertEquals(1, this.logged.size());
        Assertions.assertEquals(Level.WARNING, this.logged.getFirst().getLevel());
        Assertions.assertNotNull(this.logged.getFirst().getThrown());
    }

    @Test
    void aReloadNeverRewritesTheOperatorsFile() throws IOException {
        String theirs = "# mine\nedit:\n  unchanged: '<red>Mine</red>'\n";
        operatorWrites(theirs);

        this.reloader.reload().join();

        Assertions.assertEquals(theirs, Files.readString(this.dataFolder.resolve("messages.yml")));
    }
}
```

- [ ] Add stubs: the sealed interface in full; the reloader's methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.message.MessageReloaderTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement:
  - `loadNow`: `messages.load(MessageFiles.load(dataFolder, bundled))`.
  - `reload`:

```java
return CompletableFuture
        .supplyAsync(() -> {
            try {
                return MessageFiles.load(this.dataFolder, this.bundled);          // blocking, off the main thread
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }, this.io)
        .thenApplyAsync(node -> {                                                 // back on the main thread
            this.messages.load(node);
            return (ReloadResult) new ReloadResult.Reloaded();
        }, this.mainThread)
        .exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            this.logger.log(Level.WARNING, "Could not reload messages.yml; keeping the previous messages.", cause);
            return new ReloadResult.Failed();
        });
```

- [ ] Run the same command and expect PASS, 5 tests.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat: load and reload messages off the main thread`.

---

## Task 16: Server adapters

**Covers:** TGT-1, TGT-2, SIDE-1, SIDE-2, SIDE-3, WAX-5, EDIT-6, PLAT-3, PLAT-5.

These two classes are the only implementations that touch the world. They can only run on a server, so they have no unit test. This task ends when the project compiles. Task 17 verifies them by hand, and the final report must list them as manually verified, not as covered by tests.

**Files:**
- Create: `edit/PaperSignAccess.java`, `target/PaperSignTargeter.java`

**Interfaces:**

```java
public final class PaperSignAccess implements SignAccess {
    public PaperSignAccess(@NotNull Server server, @NotNull Logger logger);
    public static @NotNull SignPosition positionOf(@NotNull Block block);
    public static @NotNull SignFace faceOf(@NotNull Side side);
    public static @NotNull Side sideOf(@NotNull SignFace face);
}

public final class PaperSignTargeter implements SignTargeter {
    public static final double RANGE = 20.0;
    public PaperSignTargeter(@NotNull Server server);
}
```

Steps:

- [ ] Implement `PaperSignAccess`:
  - A private `signAt(position)`: `server.getWorld(position.world())`; null: null. If the chunk at `x >> 4`, `z >> 4` is not loaded: null (never load a chunk for a sign). `world.getBlockAt(x, y, z).getState()`; return it when it is an `org.bukkit.block.Sign`, otherwise null.
  - `readLines`: `List.copyOf(sign.getSide(sideOf(face)).lines())`.
  - `writeLines`: set `sign.getSide(side).line(index, line)` for the four lines, then return `sign.update(false, false)`.
  - `isWaxed`: `sign != null && sign.isWaxed()`.
  - `setWaxed`: `sign.setWaxed(waxed)`, then return `sign.update(false, false)`.
  - `callSignChange`: `server.getPlayer(player)`; null, or no sign: empty. Create `new SignChangeEvent(sign.getBlock(), bukkitPlayer, new ArrayList<>(staged), side)`, call it through `server.getPluginManager().callEvent`. Cancelled: empty. Otherwise the event's four lines, with a null line read as `Component.empty()`.
  - `sendPreview`: take a fresh sign state, set the four lines on that side of the state only, and call `player.sendBlockUpdate(sign.getLocation(), state)`. Never call `update()` on that state.
  - `sendRealSign`: when the block is a sign, `player.sendBlockUpdate(location, freshState)`; otherwise `player.sendBlockChange(location, block.getBlockData())`.
  - `openEditor`: `player.openSign(sign, side)` inside a `try`; on `RuntimeException`, log it at `Level.WARNING` with the cause and return false. Return false when the player or sign is missing.
  - `playWaxFeedback`: `world.playEffect(location, waxed ? Effect.COPPER_WAX_ON : Effect.COPPER_WAX_OFF, 0)`. For wax-off also `world.playSound(location, Sound.ITEM_AXE_WAX_OFF, SoundCategory.BLOCKS, 1.0f, 1.0f)`, because the wax-off effect has no sound of its own.
- [ ] Implement `PaperSignTargeter`:
  - `inView`: `server.getPlayer(player)`; null: empty. `player.rayTraceBlocks(RANGE)`; no hit block: empty. When the hit block's state is a `Sign`: `new SignTarget(positionOf(block), faceOf(sign.getInteractableSideFor(player)))`. Otherwise empty (TGT-2: all four sign kinds share the `Sign` state type).
  - `facing`: the sign's `getInteractableSideFor(player)`, or `FRONT` when the player or sign is missing. Paper computes this from the player's position and the sign's facing or rotation, which is SIDE-1 and SIDE-2.
- [ ] Run `./gradlew build` and expect `BUILD SUCCESSFUL`.
- [ ] Commit: `feat: add the Paper implementations of the world seam and targeter`.

---

## Task 17: Command, listeners and plugin wiring

**Covers:** CMD-1 to CMD-6, ARG-1 to ARG-8, TAB-1, TAB-5, TAB-6, PERM-1 to PERM-3, VER-1, TGT-6, TGT-7, EDIT-1, EDIT-2, ERR-1, ERR-3, section 17, section 18, THR-1, THR-3, THR-6, THR-7, PLAT-10, ARCH-1 to ARCH-3.

**Files:**
- Create: `command/SignArguments.java`, `command/SignCommand.java`, `listener/PendingClickListener.java`, `listener/SignEditorListener.java`, `listener/PlayerQuitListener.java`
- Modify: `SignEditorPlugin.java`
- Test: `command/SignArgumentsTest.java`, `listener/PendingClickListenerTest.java`, `listener/SignEditorListenerTest.java`, `listener/PlayerQuitListenerTest.java`

**Interfaces:**

```java
/** Splits the greedy argument "<lines> [<text>]" (P-1). Names no server type. */
public final class SignArguments {
    /** @param text the text after the first space with its spacing kept, or null when there is no space */
    public record Parsed(@NotNull LineSelection selection, @Nullable String text) { }

    /** @throws LineSelectionException when the first word is not a valid selection */
    public static @NotNull Parsed parse(@NotNull String argument);

    /** P-2: whether the shorthand form applies, which is when the first character is a digit. */
    public static boolean looksLikeSelection(@NotNull String argument);

    /** The same component staged for every selected line, keyed by line index. */
    public static @NotNull Map<Integer, Component> staged(@NotNull LineSelection selection, @NotNull Component line);
}

@SuppressWarnings("UnstableApiUsage")
public final class SignCommand {
    public static final String DESCRIPTION = "Edit the text of existing signs.";
    public static final List<String> ALIASES = List.of("editsign", "se");

    public static @NotNull LiteralCommandNode<CommandSourceStack> create(
            @NotNull SignActions actions, @NotNull SignTargeter targeter, @NotNull SignAccess access,
            @NotNull SignReplies replies, @NotNull Supplier<CompletableFuture<ReloadResult>> reload,
            @NotNull Executor mainThread, @NotNull String version, @NotNull Logger logger);
}
```

Steps:

- [ ] Write the failing test:

```java
class SignArgumentsTest {

    private static List<Integer> lines(SignArguments.Parsed parsed) {
        return List.copyOf(parsed.selection().lines());
    }

    @Test
    void theFirstWordIsTheSelectionAndTheRestIsTheText() {
        SignArguments.Parsed parsed = SignArguments.parse("3,1 a b c");

        Assertions.assertEquals(List.of(1, 3), lines(parsed));
        Assertions.assertEquals("a b c", parsed.text());
    }

    @Test
    void aSelectionAloneHasNoText() {
        SignArguments.Parsed parsed = SignArguments.parse("2-4");

        Assertions.assertEquals(List.of(2, 3, 4), lines(parsed));
        Assertions.assertNull(parsed.text());
    }

    @Test
    void thePlayersSpacingIsKept() {
        Assertions.assertEquals(" two  spaces ", SignArguments.parse("1  two  spaces ").text());
        Assertions.assertEquals("", SignArguments.parse("1 ").text());
    }

    @Test
    void anInvalidSelectionIsRejectedWhateverFollowsIt() {
        LineSelectionException error = Assertions.assertThrows(LineSelectionException.class,
                () -> SignArguments.parse("9 hello"));

        Assertions.assertEquals(LineSelectionException.Kind.OUT_OF_RANGE, error.kind());
    }

    @ParameterizedTest
    @CsvSource({"1,true", "4 hello,true", "9 hello,true", "foo,false", "-1,false", "',1',false", "'',false"})
    void theShorthandAppliesOnlyWhenTheFirstCharacterIsADigit(String argument, boolean expected) {
        Assertions.assertEquals(expected, SignArguments.looksLikeSelection(argument));
    }

    @Test
    void everySelectedLineGetsTheSameComponent() {
        Component line = Component.text("x");

        Assertions.assertEquals(Map.of(0, line, 2, line),
                SignArguments.staged(new LineSelection(new TreeSet<>(List.of(1, 3))), line));
    }
}
```

- [ ] Add a stub of `SignArguments` whose methods throw `UnsupportedOperationException`.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.command.SignArgumentsTest"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `SignArguments`: `parse` splits at the first space (`indexOf(' ')`); the part before it goes to `LineSelectionParser.parse`; the part after it, unchanged, is the text. `looksLikeSelection` is true when the argument is not empty and its first character is an ASCII digit. `staged` maps `lineNumber - 1` to the component.
- [ ] Run the same command and expect PASS, 12 tests.

The command tree and the plugin class can only run on a server. Implement them directly, then verify by hand with the checklist at the end. The listeners' logic is tested first, below.

- [ ] Implement `SignCommand`. It holds no state; `create` builds the whole tree. Each literal carries its own permission in `requires`, which only reads the permission (PERM-2): Brigadier checks it before parsing arguments (ARG-8) and hides the node from senders who fail it (CMD-3, PERM-3). Every `<lines>` argument is one greedy string (P-1) built by `lines(...)`. `player(...)` is the players-only check and the catch-all for failures (CMD-5, PLAT-10). `shorthand` throws the unknown-command error for anything that does not start like a selection, and for a missing `set` or `clear` permission (ARG-7, P-2). Selection errors become command syntax errors (ARG-4). Suggestions never raise (TAB-7). The reload reply hops to the main thread and ends with `exceptionally`. Below the package line and imports:

```java
/**
 * The /sign command tree. Each subcommand declares its own permission, so players are only offered, and can
 * only run, the subcommands they may use. This class only translates arguments in and messages out.
 */
@SuppressWarnings("UnstableApiUsage")
public final class SignCommand {

    public static final String DESCRIPTION = "Edit the text of existing signs.";
    public static final List<String> ALIASES = List.of("editsign", "se");

    private static final String PAGE = "page";
    // One greedy argument for "<lines> [<text>]": the command system's single-word argument stops at a comma.
    private static final String LINES = "lines";

    /** What a subcommand does once the sender is known to be a player. */
    private interface PlayerBody {
        void run(@NotNull UUID player, @NotNull CommandSender sender) throws CommandSyntaxException;
    }

    /** Everything the handlers need. */
    private record Context(@NotNull SignActions actions, @NotNull SignTargeter targeter, @NotNull SignAccess access,
                           @NotNull SignReplies replies, @NotNull Logger logger) {
    }

    private SignCommand() {
    }

    /**
     * @param reload reloads the messages off the main thread
     * @param mainThread the server's main-thread executor, for replying after a reload
     * @param version the plugin's version, from its descriptor
     */
    public static @NotNull LiteralCommandNode<CommandSourceStack> create(
            @NotNull SignActions actions, @NotNull SignTargeter targeter, @NotNull SignAccess access,
            @NotNull SignReplies replies, @NotNull Supplier<CompletableFuture<ReloadResult>> reload,
            @NotNull Executor mainThread, @NotNull String version, @NotNull Logger logger) {
        Context sign = new Context(actions, targeter, access, replies, logger);
        return Commands.literal("sign")
                .executes(context -> help(context, replies, 1))
                .then(Commands.literal("help").requires(has(Permissions.HELP))
                        .executes(context -> help(context, replies, 1))
                        .then(Commands.argument(PAGE, IntegerArgumentType.integer(1))
                                .suggests(SignCommand::suggestPages)
                                .executes(context -> help(context, replies,
                                        IntegerArgumentType.getInteger(context, PAGE)))))
                .then(Commands.literal("ui").requires(has(Permissions.UI))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.request(id, new PendingAction.OpenEditor(bypass(sender))))))
                .then(Commands.literal("set").requires(has(Permissions.SET))
                        .then(lines(sign, true, (id, sender, argument) -> set(sign, id, sender, argument))))
                .then(Commands.literal("clear").requires(has(Permissions.CLEAR))
                        .executes(context -> player(context, sign, (id, sender) ->
                                clear(sign, id, sender, LineSelection.all())))
                        .then(lines(sign, false, (id, sender, argument) ->
                                clear(sign, id, sender, selection(sign, argument)))))
                .then(Commands.literal("cancel").requires(has(Permissions.CANCEL))
                        .executes(context -> player(context, sign, (id, sender) -> actions.cancel(id))))
                .then(Commands.literal("status").requires(has(Permissions.STATUS))
                        .executes(context -> player(context, sign, (id, sender) -> actions.status(id))))
                .then(Commands.literal("copy").requires(has(Permissions.COPY))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.request(id, new PendingAction.Copy(LineSelection.all()))))
                        .then(lines(sign, false, (id, sender, argument) ->
                                actions.request(id, new PendingAction.Copy(selection(sign, argument))))))
                .then(Commands.literal("cut").requires(has(Permissions.CUT))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.request(id, new PendingAction.Cut(LineSelection.all(), bypass(sender)))))
                        .then(lines(sign, false, (id, sender, argument) -> actions.request(id,
                                new PendingAction.Cut(selection(sign, argument), bypass(sender))))))
                .then(Commands.literal("paste").requires(has(Permissions.PASTE))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.paste(id, bypass(sender)))))
                .then(Commands.literal("undo").requires(has(Permissions.UNDO))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.undo(id, bypass(sender)))))
                .then(Commands.literal("redo").requires(has(Permissions.REDO))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.redo(id, bypass(sender)))))
                .then(Commands.literal("wax").requires(has(Permissions.WAX))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.request(id, new PendingAction.Wax()))))
                .then(Commands.literal("unwax").requires(has(Permissions.UNWAX))
                        .executes(context -> player(context, sign, (id, sender) ->
                                actions.request(id, new PendingAction.Unwax()))))
                .then(Commands.literal("version").requires(has(Permissions.VERSION))
                        .executes(context -> {
                            context.getSource().getSender().sendMessage(replies.version(version));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("reload").requires(has(Permissions.RELOAD))
                        .executes(context -> reload(context, reload, replies, mainThread, logger)))
                // The short form: "/sign <lines> <text>" sets, "/sign <lines>" clears.
                .then(lines(sign, true, (id, sender, argument) -> shorthand(sign, id, sender, argument))
                        .requires(has(Permissions.SET).or(has(Permissions.CLEAR))))
                .build();
    }

    /** What a subcommand does with the text typed after it. */
    private interface ArgumentBody {
        void run(@NotNull UUID player, @NotNull CommandSender sender, @NotNull String argument)
                throws CommandSyntaxException;
    }

    private static @NotNull RequiredArgumentBuilder<CommandSourceStack, String> lines(
            @NotNull Context sign, boolean withText, @NotNull ArgumentBody body) {
        return Commands.argument(LINES, StringArgumentType.greedyString())
                .suggests((context, builder) -> suggest(context, builder, withText, sign))
                .executes(context -> player(context, sign, (id, sender) ->
                        body.run(id, sender, StringArgumentType.getString(context, LINES))));
    }

    // Only reads the permission: this also runs when the command tree is sent to a client.
    private static @NotNull Predicate<CommandSourceStack> has(@NotNull String permission) {
        return source -> source.getSender().hasPermission(permission);
    }

    // Read when the command runs, and stored with a pending action: permission is not checked again at the click.
    private static boolean bypass(@NotNull CommandSender sender) {
        return sender.hasPermission(Permissions.WAX_BYPASS);
    }

    private static int player(@NotNull CommandContext<CommandSourceStack> context, @NotNull Context sign,
                              @NotNull PlayerBody body) throws CommandSyntaxException {
        CommandSender sender = context.getSource().getSender();
        if (!(context.getSource().getExecutor() instanceof Player player)) {
            sender.sendMessage(sign.replies().message(MessageKeys.COMMON_PLAYERS_ONLY));
            return 0;
        }
        try {
            body.run(player.getUniqueId(), sender);
            return Command.SINGLE_SUCCESS;
        } catch (RuntimeException ex) {
            // No failure reaches the player as a raw server error.
            sign.logger().log(Level.SEVERE, "A /sign command failed.", ex);
            sender.sendMessage(sign.replies().message(MessageKeys.COMMON_ERROR));
            return 0;
        }
    }

    private static void set(@NotNull Context sign, @NotNull UUID player, @NotNull CommandSender sender,
                            @NotNull String argument) throws CommandSyntaxException {
        SignArguments.Parsed parsed = parsed(sign, argument);
        Component line = parsed.text() == null ? Component.empty() : SignTextFormat.toComponent(parsed.text());
        sign.actions().request(player, new PendingAction.ChangeText(
                SignArguments.staged(parsed.selection(), line), bypass(sender)));
    }

    private static void clear(@NotNull Context sign, @NotNull UUID player, @NotNull CommandSender sender,
                              @NotNull LineSelection selection) {
        sign.actions().request(player, new PendingAction.ChangeText(
                SignArguments.staged(selection, Component.empty()), bypass(sender)));
    }

    private static void shorthand(@NotNull Context sign, @NotNull UUID player, @NotNull CommandSender sender,
                                  @NotNull String argument) throws CommandSyntaxException {
        // Anything that does not start like a selection is an unknown subcommand, not a bad line number.
        if (!SignArguments.looksLikeSelection(argument)) {
            throw unknownCommand();
        }
        SignArguments.Parsed parsed = parsed(sign, argument);
        if (parsed.text() != null) {
            require(sender, Permissions.SET);
            set(sign, player, sender, argument);
        } else {
            require(sender, Permissions.CLEAR);
            clear(sign, player, sender, parsed.selection());
        }
    }

    private static void require(@NotNull CommandSender sender, @NotNull String permission)
            throws CommandSyntaxException {
        if (!sender.hasPermission(permission)) {
            throw unknownCommand();
        }
    }

    private static @NotNull CommandSyntaxException unknownCommand() {
        return CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().create();
    }

    private static @NotNull LineSelection selection(@NotNull Context sign, @NotNull String argument)
            throws CommandSyntaxException {
        return parsed(sign, argument).selection();
    }

    private static @NotNull SignArguments.Parsed parsed(@NotNull Context sign, @NotNull String argument)
            throws CommandSyntaxException {
        try {
            return SignArguments.parse(argument);
        } catch (LineSelectionException error) {
            throw new SimpleCommandExceptionType(
                    MessageComponentSerializer.message().serialize(sign.replies().selectionError(error))).create();
        }
    }

    private static int help(@NotNull CommandContext<CommandSourceStack> context, @NotNull SignReplies replies,
                            int page) throws CommandSyntaxException {
        CommandSender sender = context.getSource().getSender();
        require(sender, Permissions.HELP);
        for (Component line : replies.help(HelpPages.page(sender::hasPermission, page))) {
            sender.sendMessage(line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static @NotNull CompletableFuture<Suggestions> suggestPages(
            @NotNull CommandContext<CommandSourceStack> context, @NotNull SuggestionsBuilder builder) {
        int pages = HelpPages.pageCount(context.getSource().getSender()::hasPermission);
        if (pages > 1) {
            for (int page = 1; page <= pages; page++) {
                if (String.valueOf(page).startsWith(builder.getRemaining())) {
                    builder.suggest(page);
                }
            }
        }
        return builder.buildFuture();
    }

    private static @NotNull CompletableFuture<Suggestions> suggest(
            @NotNull CommandContext<CommandSourceStack> context, @NotNull SuggestionsBuilder builder,
            boolean withText, @NotNull Context sign) {
        try {
            SignSuggestions.Suggested suggested = SignSuggestions.arguments(builder.getRemaining(), withText,
                    selection -> existingText(context, sign, selection));
            SuggestionsBuilder offset = builder.createOffset(builder.getStart() + suggested.offset());
            suggested.values().forEach(offset::suggest);
            return offset.buildFuture();
        } catch (RuntimeException ex) {
            // Suggestions never raise an error.
            return builder.buildFuture();
        }
    }

    // The editable form of the selected lines of the sign the player is looking at.
    private static @NotNull List<String> existingText(@NotNull CommandContext<CommandSourceStack> context,
                                                      @NotNull Context sign, @NotNull LineSelection selection) {
        if (!(context.getSource().getExecutor() instanceof Player player)) {
            return List.of();
        }
        Optional<SignTarget> target = sign.targeter().inView(player.getUniqueId());
        if (target.isEmpty()) {
            return List.of();
        }
        List<Component> lines = sign.access().readLines(target.get().position(), target.get().face());
        if (lines == null) {
            return List.of();
        }
        List<String> texts = new ArrayList<>();
        for (int lineNumber : selection.lines()) {
            texts.add(SignTextFormat.toEditable(lines.get(lineNumber - 1)));
        }
        return texts;
    }

    private static int reload(@NotNull CommandContext<CommandSourceStack> context,
                              @NotNull Supplier<CompletableFuture<ReloadResult>> reload,
                              @NotNull SignReplies replies, @NotNull Executor mainThread, @NotNull Logger logger) {
        CommandSender sender = context.getSource().getSender();
        reload.get().thenAcceptAsync(result -> {
            // The player may have left while the file was read.
            if (sender instanceof Player player && !player.isOnline()) {
                return;
            }
            sender.sendMessage(replies.message(switch (result) {
                case ReloadResult.Reloaded ignored -> MessageKeys.RELOAD_SUCCESS;
                case ReloadResult.Failed ignored -> MessageKeys.RELOAD_FAILED;
            }));
        }, mainThread).exceptionally(ex -> {
            logger.log(Level.SEVERE, "Could not reply to /sign reload.", ex);
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }
}
```

- [ ] Write the failing listener tests. The handlers' logic takes plain values (ARCH-2), so it runs without a server:

```java
class PendingClickListenerTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 1, 65, 1);

    private final FakeSignAccess world = new FakeSignAccess();
    private final RecordingAudience audience = new RecordingAudience();
    private final List<LogRecord> logged = new ArrayList<>();
    private final MessageContainer messages = TestFiles.shippedMessages();
    private final SignReplies replies = new SignReplies(this.messages);
    private final PendingActions store = new PendingActions();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);
    private final SignActions actions = new SignActions(new FakeSignTargeter(), this.store, this.service,
            new Clipboards(this.world, this.service),
            new EditorSessions(this.world, this.store, this.history, this.service::isApplying, Runnable::run),
            this.history, this.replies, id -> this.audience);
    private final PendingClickListener listener = new PendingClickListener(this.actions, this.replies,
            id -> this.audience, TestLogs.recordingInto(this.logged));

    @Test
    void aClickWithNothingPendingIsLeftAlone() {
        this.world.place(POSITION, "a");

        Assertions.assertFalse(this.listener.clicked(PLAYER, POSITION));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void aClickWithAPendingActionAppliesItAndClaimsTheClick() {
        this.world.place(POSITION, "a");
        this.actions.request(PLAYER, new PendingAction.ChangeText(Map.of(0, Component.text("X")), false));

        Assertions.assertTrue(this.listener.clicked(PLAYER, POSITION));
        Assertions.assertEquals(FakeSignAccess.lines("X"), this.world.readLines(POSITION, SignFace.FRONT));
    }

    @Test
    void aFailureWhileApplyingIsLoggedReportedAndStillClaimsTheClick() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> {
            throw new IllegalStateException("another plugin broke");
        };
        this.actions.request(PLAYER, new PendingAction.ChangeText(Map.of(0, Component.text("X")), false));
        this.audience.received.clear();

        Assertions.assertTrue(this.listener.clicked(PLAYER, POSITION));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.COMMON_ERROR)), this.audience.received);
        Assertions.assertEquals(Level.SEVERE, this.logged.getFirst().getLevel());
        Assertions.assertNotNull(this.logged.getFirst().getThrown());
    }
}
```

```java
class SignEditorListenerTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 4, 64, 4);

    private final FakeSignAccess world = new FakeSignAccess();
    private final RecordingAudience audience = new RecordingAudience();
    private final List<LogRecord> logged = new ArrayList<>();
    private final MessageContainer messages = TestFiles.shippedMessages();
    private final SignReplies replies = new SignReplies(this.messages);
    private final PendingActions store = new PendingActions();
    private final SignHistory history = new SignHistory();
    private final SignEditService service = new SignEditService(this.world, this.history);
    private final EditorSessions sessions = new EditorSessions(this.world, this.store, this.history,
            this.service::isApplying, Runnable::run);
    /** Set to make the next reply through SignActions fail, which stands in for any unexpected failure. */
    private boolean failNextReply;
    private final SignActions actions = new SignActions(new FakeSignTargeter(), this.store, this.service,
            new Clipboards(this.world, this.service), this.sessions, this.history, this.replies, id -> {
                if (this.failNextReply) {
                    this.failNextReply = false;
                    throw new IllegalStateException("reply failed");
                }
                return this.audience;
            });
    private final SignEditorListener listener = new SignEditorListener(this.sessions, this.actions, this.replies,
            id -> this.audience, TestLogs.recordingInto(this.logged));

    @BeforeEach
    void placeTheSign() {
        this.world.place(POSITION, "a", "b");
    }

    private void opening(PlayerOpenSignEvent.Cause cause, boolean cancelled, boolean mayUseEditor) {
        this.listener.opening(PLAYER, POSITION, SignFace.FRONT, cause, cancelled, mayUseEditor);
    }

    @Test
    void aRightClickOpeningStartsASessionForAPlayerWithThePermission() {
        opening(PlayerOpenSignEvent.Cause.INTERACT, false, true);

        Assertions.assertTrue(this.store.session(PLAYER).isPresent());
        Assertions.assertEquals(List.of("preview"), this.world.calls);
    }

    @Test
    void withoutThePermissionThePluginDoesNothing() {
        opening(PlayerOpenSignEvent.Cause.INTERACT, false, false);

        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void aCancelledRightClickOpeningStartsNothing() {
        opening(PlayerOpenSignEvent.Cause.INTERACT, true, true);

        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = PlayerOpenSignEvent.Cause.class, names = {"PLACE", "PLUGIN", "UNKNOWN"})
    void onlyARightClickStartsASession(PlayerOpenSignEvent.Cause cause) {
        opening(cause, false, true);

        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void anOpeningByAPluginThatWasCancelledEndsTheSessionForThatSign() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        opening(PlayerOpenSignEvent.Cause.PLUGIN, true, true);

        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }

    @Test
    void anOpeningByAPluginThatWentThroughLeavesTheSessionAlone() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        opening(PlayerOpenSignEvent.Cause.PLUGIN, false, true);

        Assertions.assertTrue(this.store.session(PLAYER).isPresent());
    }

    @Test
    void earlyHandlingGivesTheConvertedLinesForASession() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        SignEditorListener.Early early = this.listener.submittedEarly(PLAYER, POSITION, SignFace.FRONT,
                List.of("a", "&cnew", "", ""));

        Assertions.assertFalse(early.cancel());
        Assertions.assertEquals(List.of(Component.text("a"), SignTextFormat.toComponent("&cnew"), Component.empty(),
                Component.empty()), early.lines());
    }

    @Test
    void earlyHandlingLeavesOtherSignChangesAlone() {
        SignEditorListener.Early early = this.listener.submittedEarly(PLAYER, POSITION, SignFace.FRONT,
                List.of("a", "b", "", ""));

        Assertions.assertFalse(early.cancel());
        Assertions.assertNull(early.lines());
    }

    @Test
    void aFailureInEarlyHandlingCancelsTheSubmissionEndsTheSessionAndTellsThePlayer() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        // Two lines instead of four makes the conversion fail.
        SignEditorListener.Early early = this.listener.submittedEarly(PLAYER, POSITION, SignFace.FRONT, List.of("a", "b"));

        Assertions.assertTrue(early.cancel());
        Assertions.assertNull(early.lines());
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.COMMON_ERROR)), this.audience.received);
        Assertions.assertEquals(Level.SEVERE, this.logged.getFirst().getLevel());
    }

    @Test
    void lateHandlingReportsTheResultToThePlayer() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);
        List<Component> lines = this.listener.submittedEarly(PLAYER, POSITION, SignFace.FRONT,
                List.of("changed", "b", "", "")).lines();

        this.listener.submittedLate(PLAYER, POSITION, SignFace.FRONT, false, lines);

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.EDIT_BEFORE_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
    }

    @Test
    void lateHandlingOfACancelledSubmissionSaysTheEditWasForbidden() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);

        this.listener.submittedLate(PLAYER, POSITION, SignFace.FRONT, true, FakeSignAccess.lines("x"));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.EDIT_FORBIDDEN)), this.audience.received);
    }

    @Test
    void lateHandlingIgnoresSignChangesWithoutASession() {
        this.listener.submittedLate(PLAYER, POSITION, SignFace.FRONT, false, FakeSignAccess.lines("x"));

        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void aFailureInLateHandlingIsLoggedAndReported() {
        this.sessions.startFromGame(PLAYER, POSITION, SignFace.FRONT);
        this.failNextReply = true;

        this.listener.submittedLate(PLAYER, POSITION, SignFace.FRONT, false, FakeSignAccess.lines("x"));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.COMMON_ERROR)), this.audience.received);
        Assertions.assertEquals(Level.SEVERE, this.logged.getFirst().getLevel());
        Assertions.assertTrue(this.store.session(PLAYER).isEmpty());
    }
}
```

```java
class PlayerQuitListenerTest {

    @Test
    void aPlayerWhoQuitsIsForgotten() {
        UUID player = UUID.randomUUID();
        FakeSignAccess world = new FakeSignAccess();
        PendingActions store = new PendingActions();
        SignHistory history = new SignHistory();
        SignEditService service = new SignEditService(world, history);
        SignActions actions = new SignActions(new FakeSignTargeter(), store, service, new Clipboards(world, service),
                new EditorSessions(world, store, history, service::isApplying, Runnable::run), history,
                new SignReplies(TestFiles.shippedMessages()), id -> null);
        actions.request(player, new PendingAction.Wax());

        new PlayerQuitListener(actions).forget(player);

        Assertions.assertFalse(actions.hasPending(player));
    }
}
```

  The tests use one more test-tree helper, `TestLogs`, which Task 15's test can also use in place of its inline handler:

```java
public final class TestLogs {

    private TestLogs() {
    }

    /** A logger that appends every record to the list and prints nothing. */
    public static @NotNull Logger recordingInto(@NotNull List<LogRecord> records) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(@NotNull LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }
}
```

- [ ] Add listener stubs: the constructors, the `Early` record, and the plain-value methods throwing `UnsupportedOperationException`. No `@EventHandler` method yet.
- [ ] Run `./gradlew test --tests "com.minecraftcitiesnetwork.signeditor.listener.*"` and expect FAIL with `UnsupportedOperationException`.
- [ ] Implement `PendingClickListener(SignActions actions, SignReplies replies, Function<UUID, Audience> audiences, Logger logger)`:

```java
@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)     // TGT-6, P-6
public void onInteract(@NotNull PlayerInteractEvent event) {
    Block block = event.getClickedBlock();
    if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || block == null
            || !(block.getState() instanceof Sign)) {
        return;                                                              // TGT-7
    }
    if (clicked(event.getPlayer().getUniqueId(), PaperSignAccess.positionOf(block))) {
        event.setCancelled(true);                                            // TGT-8
    }
}

// Plain values, so it needs no event (ARCH-2). True when the click belonged to a pending action.
boolean clicked(@NotNull UUID player, @NotNull SignPosition position) {
    if (!this.actions.hasPending(player)) {
        return false;                                                        // TGT-9
    }
    try {
        return this.actions.completePending(player, position);
    } catch (RuntimeException ex) {                                          // ERR-1
        this.logger.log(Level.SEVERE, "Could not apply a pending sign action.", ex);
        Audience audience = this.audiences.apply(player);
        if (audience != null) {
            audience.sendMessage(this.replies.message(MessageKeys.COMMON_ERROR));
        }
        return true;
    }
}
```

- [ ] Implement `SignEditorListener(EditorSessions sessions, SignActions actions, SignReplies replies, Function<UUID, Audience> audiences, Logger logger)`. It declares `record Early(@Nullable List<Component> lines, boolean cancel)`. A private `failed(player, what, ex)` logs at `Level.SEVERE` with the exception, calls `sessions.end(player)` (ERR-2) and sends `COMMON_ERROR` to the player when they are online (ERR-1). Three handlers, each of which only reads plain values from its event and calls a package-private method:
  - `@EventHandler(priority = EventPriority.MONITOR)` on `PlayerOpenSignEvent` calls `opening(player id, positionOf(sign block), faceOf(event.getSide()), event.getCause(), event.isCancelled(), player.hasPermission(Permissions.UI))`.
    `opening(...)`: cause `PLUGIN`: when cancelled, `sessions.openingCancelled(player, position)`; return. Cause other than `INTERACT`: return (P-3). Cancelled, or `mayUseEditor` false: return (EDIT-1). Otherwise `sessions.startFromGame(player, position, face)`. The plugin never decides whether the editor opens (EDIT-2).
  - `@EventHandler(priority = EventPriority.LOWEST)` on `SignChangeEvent` reads the four lines as plain text with `PlainTextComponentSerializer` (a null line is `""`) and calls `submittedEarly(player, position, faceOf(event.getSide()), texts)` (SIDE-3). When the result has lines, it writes each with `event.line(index, line)` (EDIT-8). When the result says cancel, it calls `event.setCancelled(true)` (ERR-3).
    `submittedEarly(...)`: `new Early(sessions.convert(...).orElse(null), false)`; on `RuntimeException`, `failed(...)` and `new Early(null, true)`.
  - `@EventHandler(priority = EventPriority.MONITOR)` on `SignChangeEvent` calls `submittedLate(player, position, face, event.isCancelled(), a copy of event.lines() with null read as Component.empty())`. A monitor handler never changes the event.
    `submittedLate(...)`: `sessions.finish(...)`; when it returns a result, `actions.reportSubmission(player, result)`; on `RuntimeException`, `failed(...)`.
- [ ] Implement `PlayerQuitListener(SignActions actions)`: `@EventHandler` on `PlayerQuitEvent` calls `forget(event.getPlayer().getUniqueId())`; `forget(UUID)` calls `actions.forget(player)` (TGT-11).
- [ ] Run the same command and expect PASS, 19 tests.
- [ ] Implement `SignEditorPlugin`:

```java
/** Owns the messages, the executors and the per-player stores, and registers the command and listeners. */
@SuppressWarnings("UnstableApiUsage")
public final class SignEditorPlugin extends JavaPlugin {

    private static final long SHUTDOWN_SECONDS = 10;

    private final MessageContainer messages = new MessageContainer();
    private ExecutorService io;
    private SignActions actions;

    @Override
    public void onEnable() {
        Executor mainThread = getServer().getScheduler().getMainThreadExecutor(this);
        ClassLoader pluginClassLoader = getClass().getClassLoader();
        // The only background work is reading messages.yml on reload.
        this.io = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "SignEditor-io");
            thread.setContextClassLoader(pluginClassLoader);
            thread.setDaemon(true);
            return thread;
        });

        MessageReloader reloader;
        try (InputStream bundled = getResource(MessageFiles.FILE_NAME)) {
            if (bundled == null) {
                throw new IOException("No bundled " + MessageFiles.FILE_NAME + " in the jar");
            }
            reloader = new MessageReloader(getDataPath(), bundled.readAllBytes(), this.messages, this.io, mainThread,
                    getLogger());
            // Synchronous: the plugin cannot run without its messages, and the server is still starting.
            reloader.loadNow();
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not load " + MessageFiles.FILE_NAME + "; disabling.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        SignAccess access = new PaperSignAccess(getServer(), getLogger());
        SignTargeter targeter = new PaperSignTargeter(getServer());
        Function<UUID, Audience> audiences = getServer()::getPlayer;
        SignHistory history = new SignHistory();
        PendingActions store = new PendingActions();
        SignEditService service = new SignEditService(access, history);
        Clipboards clipboards = new Clipboards(access, service);
        EditorSessions sessions = new EditorSessions(access, store, history, service::isApplying, mainThread);
        SignReplies replies = new SignReplies(this.messages);
        SignActions signActions = new SignActions(targeter, store, service, clipboards, sessions, history, replies,
                audiences);
        this.actions = signActions;

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> event.registrar().register(
                SignCommand.create(signActions, targeter, access, replies, reloader::reload, mainThread,
                        getPluginMeta().getVersion(), getLogger()),
                SignCommand.DESCRIPTION, SignCommand.ALIASES));

        PluginManager plugins = getServer().getPluginManager();
        plugins.registerEvents(new PendingClickListener(signActions, replies, audiences, getLogger()), this);
        plugins.registerEvents(new SignEditorListener(sessions, signActions, replies, audiences, getLogger()), this);
        plugins.registerEvents(new PlayerQuitListener(signActions), this);
    }

    @Override
    public void onDisable() {
        if (this.actions != null) {
            // Players get the real sign back and removed wax is restored before the plugin goes away.
            this.actions.endAll();
        }
        if (this.io == null) {
            return;
        }
        this.io.shutdownNow();
        try {
            if (!this.io.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
                getLogger().severe("The message reload thread did not shut down in time.");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            getLogger().log(Level.SEVERE, "Interrupted while shutting the message reload thread down.", ex);
        }
    }
}
```

  The plugin writes no file other than through `MessageFiles.load`, and creates no settings file (CFG-1, CFG-2). Per-player state lives only in the stores created here (PLAT-6), and a reload touches none of them (RLD-3).
- [ ] Run `./gradlew build` and expect `BUILD SUCCESSFUL`.
- [ ] Check ARCH-1: `grep -rlE "^import (org\.bukkit|io\.papermc|com\.mojang)" src/main/java` lists only `SignEditorPlugin`, `command/SignCommand`, `edit/PaperSignAccess`, `target/PaperSignTargeter` and the three listeners.
- [ ] Verify on a server. Run `./gradlew runServer`, accept the EULA in `run/eula.txt` on the first start, and run it again.

  From the console (no player needed):

  | Step | Expected |
  |---|---|
  | Server start | `SignEditor` enables with no error; `run/plugins/SignEditor/messages.yml` and `defaults/messages.yml` exist |
  | `sign` | The help listing, 15 entries over two pages |
  | `sign help 2` | Page 2 of 2 |
  | `sign version` | The version from `gradle.properties` |
  | `sign set 1 x` | "Only players can use this command." |
  | Edit `messages.yml`, then `sign reload` | "Messages reloaded." and the new wording is in use |
  | Break `messages.yml`, then `sign reload` | The failure reply, a warning with the cause in the log, old wording still in use |
  | `stop` | No error and no "did not shut down" line |

  In the game, as an operator, with one sign of each kind (standing, wall, hanging, wall hanging):

  | Step | Expected |
  |---|---|
  | Type `/sign ` | Completions: the subcommands and `1` to `4` |
  | Look at a sign, `/sign set 1 &cHello &lWorld` | Line 1 changes; before and after report with line 1 highlighted |
  | `/sign 2-3 x`, then `/sign 2-3` | Lines 2 and 3 set, then cleared |
  | `/sign 9 hi`, `/sign set 3-1 x`, `/sign foo` | Out-of-range error, reversed-range error, unknown-command error |
  | `/sign set 1 ` then press tab | The current text of line 1 in `&` form |
  | Stand behind a standing sign, `/sign set 1 back` | The back side changes |
  | Look away, `/sign set 1 later`, right-click a sign | "Right-click a sign" hint, then the edit; the editor does not open |
  | `/sign status`, `/sign cancel` | Status lists history, waiting action and clipboard; cancel confirms |
  | `/sign copy 1-2`, look at another sign, `/sign paste` | Lines 1 and 2 are pasted, others untouched |
  | `/sign cut`, `/sign undo`, `/sign redo` | Sign blanked, restored, blanked again |
  | `/sign wax`, `/sign unwax` | Wax particles and sound each time; right-click does not open a waxed sign |
  | Wax a sign, `/sign set 1 x` as operator | Text changes and the sign is still waxed |
  | `/sign ui` on a coloured sign | The editor opens showing `&` codes; submit an edit; the sign shows colours; report printed |
  | Right-click an unwaxed sign, change one line | Same behaviour as `/sign ui`; untouched lines keep their formatting |
  | `/sign ui`, submit once | Exactly one report, and `/sign status` shows one more undo (confirms P-3 whichever way `openSign` behaves) |
  | Place a new sign and type text | Plain game behaviour: `&` is not converted and no report is printed |
  | Open the editor and press Escape without changes | "The sign did not change." |
  | `/sign ui` on a waxed sign | Editor opens; after submitting, the sign is waxed again |
  | Remove operator status, grant only `signeditor.command.set` | Only `set` and the shorthand complete and run; right-click editing is the plain game editor |
  | Install a plugin that cancels `SignChangeEvent`, then `/sign set 1 x` | "You may not edit that sign." and the sign is unchanged |
  | Disconnect with a waiting action, reconnect, `/sign status` | Nothing waiting, empty clipboard, no history |

- [ ] Record which rows passed. Fix any failure with a test first where the fault is in a rule class.
- [ ] Commit: `feat: register the /sign command, the listeners and the plugin wiring`.

---

## Task 18: Live-server tests

**Covers:** the live-server tier the project owner asked for after the spec was approved (spec sections 3.2 and 19.2 are updated to match). It turns most of the Task 17 hand checklist into repeatable tests against a real Paper 26.3 server: CMD-1 to CMD-5, ARG-1 to ARG-4, PIPE-1 to PIPE-10, TGT-1 to TGT-8, EDIT-1 to EDIT-9, WAX-1 to WAX-4, WAX-10 to WAX-12, CLIP-2, CLIP-5, CLIP-10, HIST-5, HIST-6, RLD-1, TAB-1, TAB-3, PERM-1, PERM-3.

The tool is plugwright: a Gradle plugin that downloads Paper, installs the built jar, starts the server and drives it with bots from TypeScript specs. It needs Node.js. The setup follows the sibling project whose bots move, look and click.

**Files:**
- Modify at the project root: `gradle/libs.versions.toml`, `build.gradle.kts`, `CLAUDE.md`
- Create under `src/test/e2e/`: `package.json`, `tsconfig.json`, `.gitignore`, `plugins/bots-1-21-11.ts`, `tests/support/signs.ts`, `tests/plugin.spec.ts`, `tests/edit.spec.ts`, `tests/editor.spec.ts`. `package-lock.json` is written by the first run.

**What these tests can and cannot reach**

| Reached | Not reached; stays on the Task 17 hand checklist |
|---|---|
| Plugin enables; console commands; reload | Wax particles and sounds |
| Every subcommand as an operator; aliases; a player with no permission | Wall, hanging and wall hanging signs (the specs use a standing sign) |
| Real signs: text, colours, wax state, front and back | A new sign being placed and typed on |
| Ray-trace targeting and the pending right-click | Another plugin cancelling the sign change event |
| The sign editor: opened by `/sign ui` and by right-click, the preview in `&` form, submitting, the real sign put back | A player holding one permission only (the test server has no permission plugin) |
| Tab completion as the client receives it | Reload with a broken file |

Facts the setup depends on, each found by running it:

- **The bots join as 1.21.11.** That is the newest protocol the bot library is tested on. ViaVersion and ViaBackwards on the test server translate. The runner plugin `plugins/bots-1-21-11.ts` wraps the session's bot factory to set the version.
- **A bot must end its ticks.** Since 26.3 the server kicks a client that sends a second position packet without saying its tick is over. The runner plugin follows every movement packet (`position`, `position_look`, `look`, `flying`) with `tick_end`. With that, bots walk, look and click.
- **Bot names must be unique.** Plugwright draws four hex digits; two bots with one name share history and clipboard. The runner plugin replaces each invented name with `pw_<run>_<n>`.
- **Plugwright downloads the oldest Paper build of a version**, which for 26.3 crashes when players join and leave quickly. The build script replaces `server.jar` with the build pinned in the version catalog and checks its sha256.
- **Paper 26.3 turns the whitelist on.** The build script rewrites `white-list` and `enforce-whitelist` in `server.properties` before every start, and creates the file on a first run.
- **`plugwrightTest` does not run through the `plugwrightTestLocal` task**, so the two fixes above hook onto both names.
- **The server drops the second look a bot sends after a teleport**, and the bot never repeats it. The `face` helper asks the server for the player's rotation and resends until they agree.
- **A bot holds sign text as its client received it**: a plain string for an unstyled line and a component for a styled one. The helpers flatten both. `is_waxed` is `1` or `0`.
- **Console replies carry colour codes** (`§x`); `consoleReply` strips them.
- **A player with no permission gets no completion reply at all**, and command syntax errors do not reach the bot's chat. Such specs assert that nothing happened.

Steps:

- [ ] Add to `gradle/libs.versions.toml`, under `[versions]`:

```toml
plugwright = "3.0.0"
plugwright-minecraft = "26.3"
plugwright-paper-build = "259"
plugwright-paper-sha256 = "5efbc6ce4b8e128bfa77fa0d3e79132dfeaaab827abe0f87dd930535e5e489fd"
```

  and under `[plugins]`: `plugwright = { id = "io.github.drownek.plugwright", version.ref = "plugwright" }`.

- [ ] Add to `build.gradle.kts`: these imports as the first lines, `alias(libs.plugins.plugwright)` in `plugins`, and the block below at the end. The ports are not the defaults and not the sibling projects', so two test servers can run on one machine.

```kotlin
import groovy.json.JsonSlurper
import java.net.URI
import java.security.MessageDigest
import me.drownek.plugwright.local.LocalMode
```

```kotlin
/*
 * Live-server tests: a real Paper server with the built plugin installed, driven by bots.
 *
 *     ./gradlew plugwrightTest                     every spec
 *     ./gradlew plugwrightTest -PtestFiles=editor  one file
 *     ./gradlew plugwrightRunServerLocal           the server alone, to poke at
 *     ./gradlew plugwrightCleanLocal               wipe the server's data
 *
 * Never wired into test, check or build: it downloads a server and takes minutes.
 */
plugwright {
    testsDir.set(file("src/test/e2e"))

    environments {
        create("local", LocalMode) {
            minecraftVersion.set(libs.versions.plugwright.minecraft.get())
            // Records agreement to the Minecraft EULA (https://aka.ms/MinecraftEULA).
            acceptEula.set(true)

            // Not the defaults (25565 and 25575): another project's test server, or a real one,
            // may be running on this machine, and two servers on one port fail in ways that
            // look like test failures.
            port.set(25865)
            rconPort.set(25875)

            downloadPlugins {
                // The bots speak 1.21.11, the newest protocol the bot library is tested on, and
                // the server is 26.3. These two let an older client join a newer server.
                url("https://hangarcdn.papermc.io/plugins/ViaVersion/ViaVersion/versions/5.12.2/PAPER/ViaVersion-5.12.2.jar")
                url("https://hangarcdn.papermc.io/plugins/ViaVersion/ViaBackwards/versions/5.12.2/PAPER/ViaBackwards-5.12.2.jar")
            }

            plugins {
                local("bots-1-21-11")
            }
        }
    }
}

// Two things plugwright 3.0.0 gets wrong for this server, put right before every start.
// Plugwright registers its tasks late, so match by name instead of tasks.named(...).
tasks.matching { it.name in setOf("plugwrightTest", "plugwrightTestLocal", "plugwrightRunServerLocal") }.configureEach {
    val runDir = layout.projectDirectory.dir("src/test/e2e/generated/local/run")
    val minecraft = libs.versions.plugwright.minecraft.get()
    val paperBuild = libs.versions.plugwright.paper.build.get()
    val paperSha256 = libs.versions.plugwright.paper.sha256.get()

    doFirst {
        // 1. It downloads the oldest build of a version: for 26.3 that is an alpha whose chunk
        //    system crashes the server when a player joins and leaves in the same moment, which
        //    a test suite does constantly. The build named in the version catalog replaces it.
        //    The jar in place is recognised by its sha256, so the download happens once: the
        //    jar survives plugwright's clean of the run directory.
        fun sha256Of(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
        val serverJar = runDir.file("server.jar").asFile
        if (!serverJar.exists() || sha256Of(serverJar) != paperSha256) {
            val build = JsonSlurper().parse(
                URI("https://fill.papermc.io/v3/projects/paper/versions/$minecraft/builds/$paperBuild").toURL()
            ) as Map<*, *>
            val download = ((build["downloads"] as Map<*, *>)["server:default"] as Map<*, *>)["url"] as String
            logger.lifecycle("Replacing the test server with Paper $minecraft build $paperBuild")

            val fetched = temporaryDir.resolve("paper-$minecraft-$paperBuild.jar")
            URI(download).toURL().openStream().use { input ->
                fetched.outputStream().use { output -> input.copyTo(output) }
            }
            check(sha256Of(fetched) == paperSha256) {
                "Paper $minecraft build $paperBuild has sha256 ${sha256Of(fetched)}, not the $paperSha256 recorded in the version catalog."
            }
            fetched.copyTo(serverJar, overwrite = true)
        }

        // 2. Paper 26.3 turns the whitelist on in the server.properties it writes, and the bots
        //    are strangers with a new name each run. Plugwright has no setting for it.
        val properties = runDir.file("server.properties").asFile
        //    On a first run the file does not exist yet; the server fills in the rest of it.
        val kept = if (properties.exists()) properties.readLines() else emptyList()
        properties.writeText((kept.filterNot { it.startsWith("white-list=") || it.startsWith("enforce-whitelist=") }
            + listOf("white-list=false", "enforce-whitelist=false")).joinToString("\n", postfix = "\n"))
    }
}
```

- [ ] Create `src/test/e2e/package.json` (`"type": "module"`, dependency `@plugwright/runner` `^3.0.0`, dev dependencies `typescript`, `rimraf`, `@types/node`), `tsconfig.json` (ES2022 modules, `outDir` `./dist`, includes `tests/**/*.ts` and `plugins/**/*.ts`) and `.gitignore` (`node_modules/`, `.npmrc`, `dist/`, `generated/`). Writing them by hand replaces the interactive `./gradlew plugwrightInit`.
- [ ] Create `src/test/e2e/plugins/bots-1-21-11.ts`: a `definePlugin` whose `setup({ session })` wraps `session.createBot` to (1) pass `version: '1.21.11'`, (2) replace a name matching `/^pw_[0-9a-f]{4}$/` with `pw_<run>_<n>`, and (3) wrap the bot client's `write` so each movement packet is followed by `write('tick_end', {})`.
- [ ] Create `src/test/e2e/tests/support/signs.ts`. One arena: a stone floor at y 200, one standing sign at `0 201 2` facing north, the player at `0.5 201 0.5`. Exports:

| Helper | Does |
|---|---|
| `freshSign(server, player, ...lines)` | Builds the arena once; replaces the sign with a new unwaxed one holding these front lines; makes the player an operator; stands them in front of it, looking at it |
| `standBehindSign(server, player)` | Moves the player to the back of the sign, looking at it |
| `removeSign(server)` | Sets the sign's block to air |
| `lookAtSign`, `lookAway`, `rightClickSign` `(server, player)` | Turn the player through `face`, which waits until the server agrees; the click uses the bot's block activation |
| `seenLines(player, side)`, `seenData(player)` | The sign as the player's client holds it: plain lines, or everything as JSON text |
| `expectLines`, `expectBackLines`, `expectData(player, pattern)`, `waxed(state)` | Wait until the player sees that |
| `editorOpening(player)` | A promise for the server's open-sign-editor packet; call it before the command or click |
| `submitEditor(player, ...lines)` | Sends the four lines, as pressing Done does |
| `completions(player, text)` | Tab completions as strings |
| `consoleReply(server, command)` | Console output without colour codes |
| `until`, `settle` | Wait for a condition; wait ten ticks |

- [ ] Create the specs. Each test that touches a sign starts with `freshSign`, so no test sees another's text. Wording is asserted against the shipped `messages.yml`.

| File | Tests |
|---|---|
| `plugin.spec.ts` (9) | Enables and `/sign version`; console is told commands need a player; console reads version and help page 2; help pages for an operator; both aliases; a player without permissions can run nothing; an operator is offered all 15 subcommands; reload; "nothing to undo / redo / paste / cancel" and an empty status |
| `edit.spec.ts` (16) | `set` on the sign in view with colour and the before/after report; list and range; the short form sets and clears; `clear` with and without lines; an unchanged edit; bad line numbers change nothing; the pending right-click and status; `cancel`; undo and redo; copy and paste to another sign; cut; wax and unwax; a wax-bypass edit keeps the wax; completions of selections and of the sign's own text; the back side from behind; undo on a removed sign |
| `editor.spec.ts` (6) | `/sign ui` shows the `&` form and Done applies colours; closing unchanged reports "did not change" and puts the real sign back; one trip through the editor is one history entry and untouched lines keep formatting (confirms P-3); `/sign ui` by right-click; the game's own editor takes codes and can be undone; a waxed sign opens for a bypass player and is waxed again after |

- [ ] Run `TEST_TIMEOUT=90000 ./gradlew plugwrightTest` and expect 31 passed. The first run downloads Paper. When a spec fails, read `src/test/e2e/generated/local/run/logs/latest.log` first. A failure is a real fault in `PaperSignAccess`, `PaperSignTargeter`, `SignCommand` or a listener unless the cause is one of the bot facts above: fix the code, and add a unit test first where the fault is in a rule class.
- [ ] Check the server log of that run for `ERROR`, `SEVERE`, `Exception` and "did not shut down": expect none.
- [ ] Run `./gradlew build` and confirm from its task list that no `plugwright` task ran: the live tests stay a separate task.
- [ ] Add to `CLAUDE.md`: the `plugwrightTest` command and the bot facts above.
- [ ] Commit: `test: add live-server tests`.

---

## Task 19: CI, user documentation and CLAUDE.md

**Covers:** REL-1 to REL-10, BUILD-10.

**Files:**
- Create: `.github/workflows/build.yml`, `README.md`
- Modify: `CLAUDE.md`

Steps:

- [ ] Copy the playbook's `skills/release/references/build.yml` to `.github/workflows/build.yml`. Keep `java-version: '25'` (the toolchain version in `gradle/libs.versions.toml`), the branch list `main`, `master`, `develop`, `permissions: contents: read`, the concurrency group with `cancel-in-progress: true`, the `./gradlew build` step and the 14-day artefact (REL-1 to REL-4). Add no `deploy.yml` (REL-5). Do not run the live-server tests in this workflow: they download a server and are slower than the unit suite.
- [ ] Check it: `grep -nE "java-version|gradlew build|retention-days|cancel-in-progress|contents: read" .github/workflows/build.yml` shows all five.
- [ ] Write `README.md` for server operators (REL-10): what the plugin does; requirements (Paper 26.3 or newer, no other plugin); installation; the command table with the shorthand; formatting codes with examples; line selection with examples; the permission table and the wax bypass node; how to edit and reload `messages.yml` and what `defaults/messages.yml` is for; how other plugins veto edits (cancel or change `SignChangeEvent`); the known limitations of spec section 21 that an operator will meet (L-1 to L-7). End with the release rules for maintainers (REL-6 to REL-9): `-SNAPSHOT` development versions, bare-version tags, the bump table, and that release notes list every message key and permission node added, renamed or removed.
- [ ] Complete `CLAUDE.md`: the package layout (one line per package, as in spec section 3.3 plus the added types); the rules worth knowing (only `SignEditorPlugin`, `SignCommand`, `PaperSignAccess`, `PaperSignTargeter` and the listeners may import server types; add a message key in both `messages.yml` and `MessageKeys`; add a permission in both `Permissions` and `paper-plugin.yml`; rule tests assert on result cases; `PaperSignAccess`, `PaperSignTargeter`, `SignCommand` and the listeners are verified by the live-server tests and, for the sign editor screen, by hand with the Task 17 checklist); decisions P-1 to P-10 in one line each.
- [ ] Run `./gradlew build` and expect `BUILD SUCCESSFUL`.
- [ ] Commit: `docs: add CI, the operator guide and project notes`.

---

## Amendments after review

The tasks above are the steps as they were carried out. A review of the finished tree then changed the
design in the places below. The code and the spec are current; the listings in the tasks are not.

| Area | As planned in the tasks | As built |
|---|---|---|
| Staged lines, clipboard, history | `Map<Integer, Component>` passed between classes | `edit.LinePatch`, a record that owns writing over a side, taking lines from a side and the difference of two sides |
| Selection errors | `LineSelectionException` with a `Kind` enum and loose fields | `selection.LineSelectionError`, a sealed interface with one record per error; the exception carries it |
| Selection | `contains` and loops from 1 to 4 at each use | `LineSelection.indices()`, `coversEveryLine()`, `MIN`, `MAX`, `COUNT` |
| Edit outcomes | Each caller compared before, staged and after | `EditResult.of(before, staged, after)` names the outcome; `Changed` and `Unchanged` share `EditResult.Saved` |
| Wax on a command edit (Task 8) | Remove the wax, edit, put it back | The wax stays on: the API writes text to a waxed sign. Only an editor session removes it (spec WAX-11, WAX-12, L-8) |
| `SignEditService` | An `applying` flag and `isApplying()` so the listener could tell the plugin's own event | `PaperSignAccess.raised(event)` knows the event it is dispatching; the service has `refusal(...)` and `conclude(...)`, which the editor path shares |
| Per-player waiting state | `target.PendingActions` holding a pending action and an editor session side by side | Package `waiting`: `Waiting` (sealed: `PendingAction`, `EditorSession`) and `WaitingSlots`, one slot per player; replacing or clearing a slot cleans up a session |
| Opening the editor (P-3) | An `opening` guard and a listener branch for a cancelled `PLUGIN` opening | `SignAccess.openEditor` returns false when the opening was refused; `OpenResult` is `Opened`, `Refused(reason)`, `Failed` |
| Command arguments (P-1) | `SignArguments.parse` called inside each handler, errors sent as chat messages | `command.LineArguments`: three `CustomArgumentType.Converted` types over a greedy string. A bad selection is a syntax error, and `/sign clear 1 junk` is rejected |
| `SignCommand` | Static methods passing every dependency along | An instance built by `static create(...)` |
| Listeners | `PendingClickListener.clicked(...)`; the editor listener read `isApplying()` | The click listener hands straight to `SignActions.completePending`; failures go through `SignActions.failed`, which logs, clears the slot and tells the player |
| Text format | Hand-written tables of code letters and hex parsing | The letters come from Adventure (`CharacterAndFormat`, `LegacyComponentSerializer.parseChar`), hex from `TextColor.fromCSSHexString` |
| World reads | A block state snapshot for every read | `getState(false)` for reads; a snapshot only where the plugin writes |
| Messages | Static `MessageFiles` methods that parsed the bundled file on each load | A `MessageFiles` instance that parses the bundled file once; `writeReference()` and `load()` |
| Live-test server (Task 18) | A `doFirst` hook that downloaded the Paper build and rewrote `server.properties` | The `PaperServerJar` task in `buildSrc` (inputs and outputs declared, so it is skipped when nothing changed) that `plugwrightProvisionLocal` depends on; the whitelist is turned off with plugwright's `writeFiles` |
| Live-test helpers (Task 18) | Bots turned themselves, and a helper retried until the server agreed; fixed waits; raw packets | The server places and turns the bots (`tp` with a rotation); `expect.poll` and `poll`; `bot.updateSign`; prismarine-chat for sign text; a rejected command is awaited by its own error message |
| Build | No configuration cache | `org.gradle.configuration-cache=true`; plugwright tasks are marked incompatible, so a live-test run does without it |
| Sign side | `SignPosition` and `SignFace` as two parameters; `target.SignTarget` | `edit.SignSide`, one record, everywhere |
| Wax during an editor session (P-8) | A `waxRemoved` flag on the session; wax put back on the next tick through an executor | `edit.WaxSuspensions` holds which signs have wax off and for whom, driven by the player's slot (`WaitingSlots.takeWaxOff`). The wax goes back inside the monitor handler: the game checks wax before it raises the event, and the live suite confirms the write still lands. A suspended sign still counts as waxed |
| Editor session | One record with nullable `staged` | Sealed `EditorSession`: `Open(side, shown)` and `Submitted(side, before, staged)`. "Before" is read at submission, not at opening |
| Sessions the game gave up on | Not handled (limitation L-6) | A per-tick sweep ends a session when `Sign.getAllowedEditorUniqueId` no longer names its player, and tells the player |
| `/sign ui` on a sign someone else has open | Opened, taking the other player's editor away | `OpenResult.InUse` |
| Edit outcomes | `Reverted` beside `Forbidden`, with the same reply | One case, `Forbidden`; `Refused` groups `SignGone` and `WaxedForbidden` |
| History flag | `EditRequest.recordHistory` | `apply` remembers, the private `write` does not; undo and redo call `write` |
| Side facing the player (Task on targeting) | Computed from block data and eye position | `Sign.getInteractableSideFor`, the game's own rule |
| Wiring | Built once in the plugin class and again in `TestWiring` | `SignEditorWiring.over(...)`, used by both |
| Leaving a session | Wax put back; nothing else | Every exit of a session from its slot also revokes the game's editor grant (`SignAccess.revokeEditor`), so a submission after `/sign cancel` is dropped and not written with its codes as text |
| `/sign cancel` wording | "Cancelled the waiting action." | "Cancelled.", since it also ends an open sign editor; the help line and the permission description say both |
| `/sign status` | The right-click hint for anything outstanding | The hint only for an action that waits for a right-click |
| `/sign unwax` on a sign open in an editor | Not considered | Forgets the suspension and always writes the wax off |
| Live tests | One bot per test | A two-player spec through the runner's `createPlayer` (`InUse`, a suspended sign still counts as waxed) |
| Line of sight (TGT-1) | A fixed 20 blocks | The player's own reach (`Attribute.BLOCK_INTERACTION_RANGE`): `/sign ui` from 9 to 20 blocks found the sign and then could not open the editor. The hand check "`/sign ui` from 15 blocks away" is gone: a live spec covers a sign out of reach |
| Comparing lines | `equals` on components | `edit.SignLines.same`, which compares a line's leaves and the click on its root (`text.LineLeaves`: each stretch with its full style; Adventure's `compact()` is not a canonical form): `/sign 1 &l-=+=-` on a line that already read that way answered "another plugin refused the edit", or reported a change, when the stored tree differed from the plugin's |

## Self-check

- Every requirement ID in the spec appears in a **Covers** line or in the last row of the requirement map.
- Type and method names match between the task that creates them and the tasks that call them: `SignAccess` (7, used in 8 to 17), `SignEditService.apply`, `isApplying`, `undo`, `redo`, `setWax` (8 to 10, used in 11 to 17), `Clipboards` (11, used in 14 and 17), `EditorSessions` (12, used in 14 and 17), `SignReplies` (13, used in 14 and 17), `SignActions` (14, used in 17), `MessageReloader` (15, used in 17).
- The unit suite does not reach `PaperSignAccess`, `PaperSignTargeter`, `SignCommand`, `SignEditorPlugin` or the `@EventHandler` methods of the three listeners (their logic methods are unit-tested). Task 18's live-server tests cover them, including the sign editor round trip. Wax particles and sounds, the other three sign kinds, a newly placed sign, a single-permission player and a vetoing plugin stay on the Task 17 hand checklist.
