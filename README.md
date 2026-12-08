# SignEditor

SignEditor lets players change the text of signs that already exist. They can use the `/sign`
command or the game's own sign editor. The sign is never broken and replaced, so its position,
wax and the text on its other side stay as they are.

## Requirements

- Paper 26.3 or newer. Folia is not supported.
- No other plugin is needed.

## Install

1. Download `signeditor-<version>.jar` from the
   [latest release](https://github.com/MCCitiesNetwork/sign-editor/releases/latest) and put it in the
   server's `plugins` folder.
2. Start the server.
3. Give players the permissions they need. By default only operators have them.

## Commands

`/sign` has the aliases `/editsign` and `/se`. A player only sees, and can only run, the
subcommands they have permission for.

A command acts on the sign the player is looking at, if it is within their reach: as far as they
could right-click it. With no sign in view,
the command waits, and the next sign the player right-clicks receives it. A standing or hanging
sign has two sides: the side facing the player is the one that changes.

| Command | What it does |
|---|---|
| `/sign help [page]` | Lists the commands you can use. `/sign` alone does the same. |
| `/sign ui` | Opens the sign editor on a sign, showing its text with `&` codes. |
| `/sign set <lines> [text]` | Sets the lines to the text. With no text, blanks them. |
| `/sign <lines> <text>` | Short form of `set`. |
| `/sign clear [lines]` | Blanks the lines, or the whole side. |
| `/sign <lines>` | Short form of `clear`. |
| `/sign copy [lines]` | Copies the lines, or the whole side, to your clipboard. |
| `/sign cut [lines]` | Copies the lines, then blanks them on the sign. |
| `/sign paste` | Writes your clipboard onto a sign. Lines you did not copy are left alone. |
| `/sign undo` | Reverts your latest sign edit. |
| `/sign redo` | Reapplies the edit you last undid. |
| `/sign wax` | Waxes a sign. |
| `/sign unwax` | Removes the wax from a sign. |
| `/sign cancel` | Cancels the action that waits for a right-click, or ends an open sign editor. |
| `/sign status` | Shows your history, waiting action and clipboard. |
| `/sign version` | Shows the installed version. |
| `/sign reload` | Reloads `messages.yml`. |

A player with `signeditor.command.ui` who right-clicks an unwaxed sign gets the same editor as
`/sign ui`: `&` codes, a before and after report, and undo.

### Choosing lines

Lines are numbered 1 to 4 from the top.

| You type | Lines |
|---|---|
| `2` | 2 |
| `1,3` | 1 and 3 |
| `2-4` | 2, 3 and 4 |
| `1,3-4` | 1, 3 and 4 |

### Formatting

| Code | Result |
|---|---|
| `&0` to `&9`, `&a` to `&f` | A named colour |
| `&#RRGGBB` or `&#RGB` | An exact colour |
| `&l` `&o` `&n` `&m` `&k` | Bold, italic, underlined, strikethrough, obfuscated |
| `&r` | Back to plain |
| `\&` | A literal `&`, where it would otherwise start a code |

A colour code clears the styles before it: write `&c&lText` for red and bold, not `&l&cText`.
An `&` that does not start a code needs no backslash: `Arts & Crafts` is typed as it reads.

Examples: `/sign set 1 &aOpen`, `/sign 2-3 &#FF8800&lSale`, `/sign set 4 Fish \&chips`.

## Permissions

Every permission defaults to operators. `signeditor.command.*` grants them all.

| Permission | Allows |
|---|---|
| `signeditor.command.help` | `/sign help` |
| `signeditor.command.ui` | `/sign ui`, and the plugin's editor on right-click |
| `signeditor.command.set` | `/sign set` and its short form |
| `signeditor.command.clear` | `/sign clear` and its short form |
| `signeditor.command.copy` | `/sign copy` |
| `signeditor.command.cut` | `/sign cut` |
| `signeditor.command.paste` | `/sign paste` |
| `signeditor.command.undo` | `/sign undo` |
| `signeditor.command.redo` | `/sign redo` |
| `signeditor.command.wax` | `/sign wax` |
| `signeditor.command.unwax` | `/sign unwax` |
| `signeditor.command.wax.bypass` | Editing the text of waxed signs. The sign stays waxed. |
| `signeditor.command.cancel` | `/sign cancel` |
| `signeditor.command.status` | `/sign status` |
| `signeditor.command.version` | `/sign version` |
| `signeditor.command.reload` | `/sign reload` |

Without `signeditor.command.wax.bypass`, a player cannot change the text of a waxed sign.

## Messages

Every line the plugin sends is in `plugins/SignEditor/messages.yml`, in
[MiniMessage](https://docs.advntr.dev/minimessage) format.

- Edit the file, then run `/sign reload`. If the file has a mistake, the previous messages stay
  in use and the server log says what is wrong.
- The plugin never rewrites your file. A key you leave out uses the default wording.
- `plugins/SignEditor/defaults/messages.yml` is the default file of the installed version,
  rewritten on every start. Compare it with yours after an upgrade to see what was added.

## Protection plugins

Every edit raises the server's sign change event before anything is written. A protection
plugin that cancels that event stops the edit, and the player is told. A plugin that changes the
lines in that event has its lines written.

## Limits to know about

- One language for the whole server.
- A line a player changes in the editor keeps only text, colour and the five styles. Click
  actions and hover text on that line are lost. Lines the player leaves alone keep everything.
- Clipboard, history and waiting actions are held in memory. They are lost when the player
  leaves and when the server restarts.
- Undo and redo act on a position. If a different sign now stands there, its text is overwritten.
- A waiting action does not expire. It stays until the player right-clicks a sign, cancels,
  starts another action or leaves.
- A protection plugin that only checks block breaking and placing does not stop sign edits.
- While a player has a waxed sign open in the editor, the sign's wax is off in the world. The
  plugin still treats it as waxed, and puts the wax back when the editing session ends. If the server
  crashes or is killed in that moment, the sign stays unwaxed.
- An editor session ends when the player walks too far from the sign, the sign is removed or another
  player opens it. The player is told. The editor screen itself stays open until they close it,
  and what they then submit is not saved.

## For maintainers

Build with `./gradlew build`. `CLAUDE.md` describes the layout and the test tiers.

Releases:

- Development versions end in `-SNAPSHOT`. The version is set only in `gradle.properties`.
- A release tag is the bare version, such as `1.2.0`, with no `v`.
- Choose the bump by the largest change in the release:

  | Bump | When |
  |---|---|
  | Major | An upgrade needs action from an operator: a message key or permission renamed or removed |
  | Minor | A new command, permission or message key |
  | Patch | A fix that adds nothing new |

- Release notes list every message key and permission node added, renamed or removed.
