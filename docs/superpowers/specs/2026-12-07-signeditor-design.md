# SignEditor Design

## 1. Purpose

SignEditor is a Paper plugin that lets players change the text of signs that already exist in the world, by command or through the game's sign editor, without breaking and replacing the sign.

This document is the design specification. It lists every feature and requirement, the architecture, the conventions that apply, and the testing strategy. It is written so that someone can build the plugin from this document alone.

### 1.1 Scope

- Server: Paper only, version 26.3 or newer. No other server software and no older version is supported.
- Folia is not supported.

### 1.2 Conventions

| Convention | Meaning |
|---|---|
| `signeditor` | The permission root. The plugin's name is `SignEditor`, which is also its data folder name. |
| `/sign` | The main command. Every alias behaves the same. |
| `<x>` / `[x]` | Required argument / optional argument. |
| Line number | Position of a line on a sign, 1 to 4, top to bottom. |
| "must" | A requirement. |
| Requirement IDs (`CMD-3`) | Stable labels for traceability and tests. |

### 1.3 Glossary

| Term | Definition |
|---|---|
| Target sign | The sign a command acts on. |
| Side | Front or back of a sign. |
| Waxed sign | A sign sealed with honeycomb, so that right-clicking no longer opens the editor. |
| Pending action | An action a player has requested that waits for the player to right-click a sign. |
| Editor session | The time between the plugin opening the game's sign editor for a player and the player submitting it. |
| Component | Paper's rich text object (Adventure). Sign lines are components. |
| Editable form | A plain-text version of a sign line, with colours and styles written as `&` codes. |
| Staged text | The text the plugin proposes to write, before other plugins have had a chance to change or reject it. |
| Operator | The person who runs the server and edits the plugin's files. |

---

## 2. Feature summary

1. Set the text of one or more lines of an existing sign with one command.
2. Clear some or all lines of a sign.
3. Shorthand syntax: the words `set` and `clear` can be left out.
4. Select several lines at once with lists and ranges, such as `1,3` and `2-4`.
5. Colour and style codes typed with `&`, including 24-bit hex colours, with a backslash escape for a literal `&`.
6. Open the game's sign editor on an existing sign, preloaded with the current text in editable form.
7. The game's own right-click-to-edit gets the same formatting, history and feedback.
8. Edit either side of a sign, chosen automatically from where the player stands.
9. Apply and remove wax by command. With a bypass permission, edit the text of waxed signs; the sign stays waxed.
10. Copy, cut and paste sign lines with a per-player clipboard.
11. Undo and redo text edits with a per-player history.
12. Automatic targeting: a command acts on the sign the player is looking at. If the player is not looking at a sign, it waits for a right-click on one.
13. Cancel a pending action. Show the status of pending action, clipboard and history.
14. Before and after report in chat for every edit, with changed lines highlighted.
15. Other plugins can veto or rewrite every edit through the standard sign change event.
16. Detection and reporting when another plugin altered or silently reverted an edit.
17. One permission per subcommand, plus a wildcard.
18. Paginated help that only lists what the player may use.
19. Context-aware suggestions for subcommands, line selections, existing sign text and help pages.
20. Every message is editable by the operator in one file, written in MiniMessage.
21. Messages reload by command, without a restart. The plugin has no settings to configure.
22. No dependency on other plugins.

---

## 3. Platform, conventions and architecture

### 3.1 Constraints

| ID | Requirement |
|---|---|
| PLAT-1 | The plugin targets the Paper API at version 26.3 and the Java version that Paper version requires. |
| PLAT-2 | The plugin descriptor is `paper-plugin.yml`. Commands are registered in code, not in the descriptor. |
| PLAT-3 | The plugin uses only stable, public Paper API. It uses no reflection and no server internals. |
| PLAT-4 | Sign text is handled as components everywhere: reading, writing, clipboard and history. Section-sign strings are never stored. |
| PLAT-5 | All world access happens on the server's main thread (section 3.4). |
| PLAT-6 | Per-player state (pending action, editor session, clipboard, history) is held in memory only. It is discarded when the player disconnects and when the server stops. |
| PLAT-7 | The plugin needs no other plugin at run time. Bundled libraries are relocated under `com.minecraftcitiesnetwork.signeditor.libraries`. |
| PLAT-8 | Parsing and rules (line selection, text formatting, help paging, history) live in classes that name no server type, so they can be tested without a server. |
| PLAT-9 | Each operation returns a sealed result type with one record case per outcome. The reply is chosen by an exhaustive switch, one message per case. |
| PLAT-10 | No failure may reach the player as a raw server error. Every failure is caught and reported as in section 17. |
| PLAT-11 | Folia is not supported, and the descriptor does not claim Folia support. |

### 3.2 Conventions applied

The project follows the team's Paper plugin playbook. These conventions apply to this design.

| Area | Convention | Where it shows in this document |
|---|---|---|
| Commands, arguments, permissions | `commands` | Sections 4, 13 and 14 |
| Text a player reads | `localisation` | Section 16 |
| Scheduling and file work | `threading` | Section 3.4 |
| How it is tested | `testing` | Section 19.2 |
| Build scaffold | `project-setup` | Section 19.1 |
| Versioning and workflows | `release` | Section 19.3 |

These conventions do not apply, because the plugin has none of the things they govern: `configuration` (no settings file), `database` (no stored data), `currency` (no money), `modules` (no feature modules). The live-server test tier (`live-server-testing`) is part of this design: see section 19.2.

### 3.3 Architecture and types

The base package is `com.minecraftcitiesnetwork.signeditor`. The names below are the intended types. Each has one responsibility.

| Type | Kind | Responsibility |
|---|---|---|
| `SignEditorPlugin` | Plugin class | Owns the message container, the executors and the per-player stores. Registers the command and the listeners. |
| `command.SignCommand` | Final class, static `create(...)` | Builds the Brigadier tree. Translates arguments in and messages out. Holds only its collaborators. |
| `command.LineArguments` | Class | The argument types for `<lines>`, `<lines> [text]` and the short form: each reads one greedy string, rejects a bad selection as a syntax error and supplies suggestions. |
| `command.LinesAndText` | Record | A selection and the text after it, split from one argument. Names no server type. |
| `command.SignSuggestions` | Final class | Supplies the suggestions of section 13. |
| `selection.LineSelection` | Record | A set of line numbers. |
| `selection.LineSelectionError` | Sealed interface | One case per error of section 5, with its values. |
| `selection.LineSelectionParser` | Plain class | Section 5. Names no server type. |
| `text.SignTextFormat` | Plain class | Section 6, in both directions. Uses component types only. |
| `text.LineLeaves` | Plain class | A line taken apart into its leaves (PIPE-12). The comparison of lines and the editable form are both built on it. |
| `edit.SignLines` | Plain class | Whether two lines, or two sides, are the same (PIPE-12). |
| `help.HelpPages` | Plain class | Paging rules of section 4.5. |
| `edit.SignAccess` | Interface | The seam to the world: read a sign side, write lines, read and set wax, call the sign change event, send a client-side preview, open the editor, say whose submission the game would take for a sign and take that leave back, play wax feedback. |
| `edit.PaperSignAccess` | Class | The only implementation of `SignAccess` that touches the server. |
| `edit.SignSide` | Record | One side of one sign: a `SignPosition` and a `SignFace`. Every sign side travels as this. |
| `edit.LinePatch` | Record | Some of a side's lines by position: the text to write to them, or the text read from them. Used for staged lines, the clipboard and history. |
| `edit.SignEditService` | Class | The edit pipeline of section 8 and the wax rules of section 10, written against `SignAccess`. |
| `edit.EditResult` | Sealed interface | Outcomes: changed, unchanged (both `Saved`), forbidden, sign gone, waxed and not permitted (the last two `Refused`: known before anything is tried). An edit another plugin put back is forbidden. |
| `edit.WaxSuspensions` | Class | Which signs have their wax off for an editor session, and for which player (WAX-12). The one place that takes wax off and puts it back for a session. `WaitingSlots` drives it, so a hold begins with a session and ends when the session leaves its slot. |
| `edit.WaxResult` | Sealed interface | Outcomes of `wax` and `unwax`: applied, removed, unchanged, sign gone. |
| `target.SignTargeter` | Interface | Finds the sign in view and the side facing the player (section 7). |
| `target.SignActions` | Class | What each command does once its arguments are read: target the sign, act or wait, reply. |
| `waiting.Waiting` | Sealed interface | What a player has outstanding: a `PendingAction` or an `EditorSession`. A player has at most one. |
| `waiting.PendingAction` | Sealed interface | One case per action that can wait for a right-click. |
| `waiting.EditorSession` | Sealed interface | Section 9. `Open`: the side and the editable form the player was shown. `Submitted`: the side, the lines the sign had at submission and the lines staged. |
| `waiting.WaitingSlots` | Class | The one slot per player. Replacing or clearing a slot that holds a session cleans the session up (EDIT-12). |
| `editor.EditorSessions` | Class | The sign editor round trip of section 9. |
| `SignEditorWiring` | Record | Builds the plugin's rule classes over a `SignAccess` and a `SignTargeter`. The plugin class builds through it, and so does every test that needs more than one rule class, so those tests run the wiring that ships. |
| `clipboard.Clipboards` | Class | Per-player clipboard (section 11). |
| `history.SignHistory`, `history.HistoryEntry` | Class, record | Per-player undo and redo (section 12). |
| `message.MessageKeys` | Final class of constants | One constant per message key. |
| `message.SignReplies` | Class | Turns each result case into its message. |
| `message.MessageFiles`, `message.MessageReloader` | Classes | Section 16: the operator's file, the reference copy, and the reload. |
| `listener.PendingClickListener` | Listener | Section 7.3. |
| `listener.SignEditorListener` | Listener | Section 9. |
| `listener.PlayerQuitListener` | Listener | Section 7.5. |

Files outside the source tree: `paper-plugin.yml`, the bundled `messages.yml`, and the build files of section 19.1.

| ID | Requirement |
|---|---|
| ARCH-1 | Only `PaperSignAccess`, the `SignTargeter` implementation, the listeners, the command classes `SignCommand` and `LineArguments`, and the plugin class may name server types. |
| ARCH-2 | A listener method reads plain values from its event and passes them to a second method that takes those values. Tests call the second method. |
| ARCH-3 | Classes receive what they need from the server as constructor parameters: `SignAccess`, `SignTargeter`, a permission check as a predicate, a player lookup as a function, and executors. |

### 3.4 Threading

| ID | Requirement |
|---|---|
| THR-1 | Every command and listener does its world access on the main thread. Sign reads, sign writes and events never run on another thread. |
| THR-2 | The only blocking work is reading `messages.yml` during reload. It runs on one background executor owned by the plugin class. |
| THR-3 | The main-thread executor comes from the server scheduler. The plugin class creates both executors once and passes them down as plain `Executor` parameters. No other class looks up the scheduler. |
| THR-4 | Reload returns a future. Its reply hops back to the main thread explicitly. If the sender is a player, the reply is skipped when that player is no longer online. |
| THR-5 | The reload chain ends by logging any failure through the plugin logger and mapping it to the "reload failed" result. |
| THR-6 | On disable, the background executor is shut down and awaited for a bounded time. A timeout is logged at severe level. |
| THR-7 | The loading of messages on enable is synchronous, because the plugin cannot run without them. |

---

## 4. Commands

### 4.1 Registration

| ID | Requirement |
|---|---|
| CMD-1 | The main command is `/sign`, registered through Paper's Brigadier command API during the command lifecycle event. |
| CMD-2 | Aliases: `/editsign` and `/se`. |
| CMD-3 | Each subcommand is a literal node guarded by its permission (section 14). The client therefore only sees and completes subcommands the player may use. |
| CMD-4 | Subcommand names are lower case and matched exactly. |
| CMD-5 | Subcommands that act for a player reply "players only" to any other sender. `help`, `version` and `reload` work for every sender. |
| CMD-6 | The commands take no flags. |

### 4.2 Subcommand overview

There are 15 subcommands.

| Subcommand | Syntax | Needs a target sign | Effect |
|---|---|---|---|
| help | `/sign help [<page>]` | No | List the subcommands the sender may use. |
| ui | `/sign ui` | Yes | Open the sign editor on the sign. |
| set | `/sign set <lines> [<text>]` | Yes | Write `<text>` to each selected line. |
| clear | `/sign clear [<lines>]` | Yes | Blank the selected lines, or all lines. |
| cancel | `/sign cancel` | No | Drop the pending action or editor session. |
| status | `/sign status` | No | Show history size, pending action and clipboard. |
| copy | `/sign copy [<lines>]` | Yes | Copy lines to the clipboard. |
| cut | `/sign cut [<lines>]` | Yes | Copy lines, then blank them on the sign. |
| paste | `/sign paste` | Yes | Write the clipboard lines to the sign. |
| undo | `/sign undo` | No | Revert the latest text edit. |
| redo | `/sign redo` | No | Reapply the latest undone edit. |
| wax | `/sign wax` | Yes | Apply wax to the sign. |
| unwax | `/sign unwax` | Yes | Remove wax from the sign. |
| version | `/sign version` | No | Show the installed plugin version. |
| reload | `/sign reload` | No | Reload the message file. |

### 4.3 Syntax rules

| ID | Requirement |
|---|---|
| ARG-1 | `/sign` with no arguments behaves as `/sign help`. |
| ARG-2 | Shorthand for set: `/sign <lines> <text>` equals `/sign set <lines> <text>`. It needs the `set` permission. |
| ARG-3 | Shorthand for clear: `/sign <lines>` equals `/sign clear <lines>`. It needs the `clear` permission. |
| ARG-4 | `<lines>` is one word, parsed by the rules in section 5. A parse failure is a command syntax error whose text comes from the message file. |
| ARG-5 | `<text>` is a greedy argument: everything after `<lines>`, with the player's spacing kept. |
| ARG-6 | `<page>` is an integer of at least 1. |
| ARG-7 | Input that matches no subcommand and is not a line selection is rejected by the command system with its normal syntax error. |
| ARG-8 | Permission is checked before any argument is parsed. |

Examples:

| Input | Meaning |
|---|---|
| `/sign` | help, page 1 |
| `/sign help 2` | help, page 2 |
| `/sign set 3 foo bar` | set line 3 to `foo bar` |
| `/sign set 3,1 a b c` | set lines 1 and 3 to `a b c` |
| `/sign 4 a b c` | set line 4 to `a b c` |
| `/sign set 2` | set line 2 to empty |
| `/sign 1` | clear line 1 |
| `/sign clear` | clear all four lines |
| `/sign clear 1,2,4` | clear lines 1, 2 and 4 |
| `/sign copy 1-2,4` | copy lines 1, 2 and 4 |
| `/sign 9 hello` | syntax error: line number out of range |

### 4.4 Common execution flow

```mermaid
flowchart TD
    A[Player runs /sign ...] --> B{Permitted?}
    B -- no --> E1[Command system rejects it]
    B -- yes --> C[Parse arguments]
    C -- invalid --> E2[Syntax error from message file]
    C -- valid --> F[Run subcommand]
    F --> G{Needs a target sign?}
    G -- no --> H[Reply]
    G -- yes --> I{Sign in view?<br/>section 7}
    I -- looking at a sign --> J[Apply to that sign]
    I -- not looking at a sign --> K[Store pending action,<br/>ask for a right-click]
```

### 4.5 `help`

| ID | Requirement |
|---|---|
| HELP-1 | Lists one entry per subcommand, in the order of the table in section 4.2. |
| HELP-2 | An entry is shown only if the sender has that subcommand's permission. |
| HELP-3 | Each entry is one message from the message file, holding the syntax and a short description. |
| HELP-4 | Eight entries per page. |
| HELP-5 | The header shows the current page and the page count when there is more than one page. A single page uses a header without numbering. |
| HELP-6 | A page above the page count shows the last page. |

### 4.6 `set`

| ID | Requirement |
|---|---|
| SET-1 | `<text>` is converted with the rules in section 6.1 and staged for every selected line. All selected lines receive the same text. |
| SET-2 | Absent `<text>` stages an empty line. |
| SET-3 | The staged text is applied to the target sign through the edit pipeline (section 8). |
| SET-4 | The plugin does not limit text length. The server and client decide what fits on a sign. |

### 4.7 `clear`

| ID | Requirement |
|---|---|
| CLR-1 | Stages an empty line for each selected line. With no selection, all four lines are selected. |
| CLR-2 | Applied through the edit pipeline. In status output it appears as "change sign text", like `set`. |

### 4.8 `cancel`

| ID | Requirement |
|---|---|
| CAN-1 | If the player has a pending action or an open editor session, end it with its clean-up (EDIT-12) and confirm. |
| CAN-2 | Otherwise reply that there is nothing to cancel. |

### 4.9 `status`

| ID | Requirement |
|---|---|
| STA-1 | History: the number of edits that can be undone and the number that can be redone. |
| STA-2 | What the player has outstanding: its display name, or "none". For an action that waits for a right-click, add a hint to right-click a sign. An open sign editor gets no hint. |
| STA-3 | Clipboard: the four clipboard lines in the format of section 8.3, or "empty". Lines that were not copied are marked as unset. |

Pending action display names: copy sign text, cut sign text, paste lines from clipboard, change sign text, open sign editor, apply wax to sign, remove wax from sign.

### 4.10 `version`

| ID | Requirement |
|---|---|
| VER-1 | Shows the version from the plugin descriptor. |

### 4.11 `reload`

| ID | Requirement |
|---|---|
| RLD-1 | Reloads the message file (section 16), reading it off the main thread. |
| RLD-2 | The new messages are put in force only if the file parses. On failure the previous messages stay, the error is logged and the sender gets the failure reply. |
| RLD-4 | The reply is sent from the main thread. |
| RLD-3 | Per-player state is kept across a reload. |

Sections 10, 11 and 12 specify `wax`, `unwax`, `copy`, `cut`, `paste`, `undo` and `redo`. Section 9 specifies `ui`.

---

## 5. Line selection

| ID | Requirement |
|---|---|
| SEL-1 | A selection is a comma-separated list of items. Each item is a single line number or a range `low-high`, inclusive. |
| SEL-2 | Valid line numbers are 1 to 4. |
| SEL-3 | The result is a set of line numbers in ascending order. Order of typing, duplicates and overlaps do not matter. |
| SEL-4 | An empty item is invalid. This covers a leading comma, a trailing comma, doubled commas and an empty string. |
| SEL-5 | A range may have equal bounds (`2-2`). |
| SEL-6 | The parser treats all input as hostile. It rejects with `IllegalArgumentException` and throws nothing else. The exception carries a `LineSelectionError`: which error of the table below occurred, and its values. Letter case is folded with the root locale. |

| Input | Selected lines |
|---|---|
| `1` | 1 |
| `1-1` | 1 |
| `1,3` | 1, 3 |
| `1-3` | 1, 2, 3 |
| `1-2,4` | 1, 2, 4 |
| `2-3,1,4` | 1, 2, 3, 4 |
| `2,2,2,3,3` | 2, 3 |
| `1-3,2-4` | 1, 2, 3, 4 |

Errors:

| Error | Cause | Examples | Message values |
|---|---|---|---|
| Not a number | An item or bound is not an integer | `a`, `1-a`, `1,,3`, `,1`, `1,`, `1-` | the offending text |
| Out of range | A number is outside 1 to 4, including negatives | `0`, `5`, `0-4`, `-1` | lowest, highest, given number |
| Reversed range | Lower bound above upper bound | `3-1` | lower, upper |
| Malformed range | More than one hyphen in an item | `1-3-4`, `2-3-` | the bad item |

---

## 6. Text formatting

Players type colours and styles with `&` codes. The plugin converts between this editable form and components.

### 6.1 Player input to component

Applied to `set` text and to every line submitted from the sign editor. Not applied to `paste`, `undo` or `redo`, which write stored components unchanged.

| ID | Requirement |
|---|---|
| FMT-1 | `&` followed by a colour code (`0-9`, `a-f`) sets that named colour. Case is ignored. |
| FMT-2 | `&` followed by a style code sets that style: `k` obfuscated, `l` bold, `m` strikethrough, `n` underlined, `o` italic. `&r` resets colour and styles. Case is ignored. |
| FMT-3 | `&#RRGGBB` (six hex digits) sets that exact colour. Case is ignored. |
| FMT-4 | `&#RGB` (three hex digits) is shorthand: each digit is doubled. |
| FMT-5 | `&` followed by anything else, or at the end of the text, is a literal `&`. |
| FMT-6 | A backslash before `&` prevents conversion when the `&` would otherwise start a code or a hex colour. The backslash is removed and the `&` is kept. |
| FMT-7 | A backslash before an `&` that would not start a code is kept as typed. |
| FMT-8 | Hex colours are recognised before single codes. |
| FMT-9 | Player input never creates click actions, hover text, fonts, translations or any component feature other than colour and the five styles. Input is never parsed as MiniMessage. |

| Input | Result |
|---|---|
| `&bHELLO` | "HELLO" in aqua |
| `&AHello` | "Hello" in green |
| `&lBold &rplain` | "Bold " in bold, then "plain" unstyled |
| `a\&b` | literal text `a&b` |
| `x&y` | literal text `x&y` |
| `x\&y` | literal text `x\&y` |
| `Arts & Crafts` | literal text `Arts & Crafts` |
| `Arts&Crafts` | "Arts", then "rafts" in red |
| `Arts\&Crafts` | literal text `Arts&Crafts` |
| `&#f0f0f0Color` | "Color" in colour #F0F0F0 |
| `&#08FText` | "Text" in colour #0088FF |
| `\&#abcabc` | literal text `&#abcabc` |
| `\&#abc` | literal text `&#abc` |

### 6.2 Component to editable form

Used to preload the sign editor and to suggest existing text.

| ID | Requirement |
|---|---|
| FMT-10 | Named colours and styles become their `&` codes. Any other colour becomes `&#RRGGBB`. |
| FMT-11 | A literal `&` that would be read as a code, a three-digit hex colour or a six-digit hex colour on input is prefixed with a backslash. |
| FMT-12 | Converting a component that holds only text, colour and the five styles to editable form and back must give an equal component. |
| FMT-13 | Component features that the editable form cannot express are left out of the editable form. |

| Sign line | Editable form |
|---|---|
| "Hello" in red | `&cHello` |
| "color" in #AABBCC | `&#AABBCCcolor` |
| literal `&cHello` | `\&cHello` |
| literal `&#aabbcc` | `\&#aabbcc` |
| literal `&#abc` | `\&#abc` |
| literal `Arts & Crafts` | `Arts & Crafts` |

---

## 7. Targeting and pending actions

### 7.1 Finding the sign in view

| ID | Requirement |
|---|---|
| TGT-1 | The target is the first block on the player's line of sight within the player's own reach, found by block ray tracing. The reach is that player's block interaction range attribute: 4.5 blocks by default, more in creative mode, and whatever items, commands or plugins add. A sign a command can target is then never too far for the sign editor to open, and no distance is fixed in the plugin. |
| TGT-2 | The target counts only if its block state is a sign. All sign kinds count: standing, wall, hanging and wall hanging. |

### 7.2 Acting now or waiting for a right-click

This is fixed behaviour for every subcommand that needs a target. There is no setting for it.

| Player is looking at a sign | Player is not looking at a sign |
|---|---|
| Act on that sign at once | Store the action as pending |

| ID | Requirement |
|---|---|
| TGT-3 | When an action is stored as pending, tell the player to right-click a sign to apply it. |
| TGT-4 | A player has at most one pending action or editor session. Starting a new one first ends the old one with its clean-up. |
| TGT-5 | A pending action does not expire. It ends when the player right-clicks a sign, cancels, replaces it or disconnects. |

### 7.3 Completing a pending action by right-click

| ID | Requirement |
|---|---|
| TGT-6 | Listen for block right-clicks at the highest non-monitor priority, so other plugins see the click first. |
| TGT-7 | Ignore off-hand clicks and clicks on blocks that are not signs. |
| TGT-8 | If the player has a pending action: cancel the click, remove the pending action and apply it to the clicked sign. |
| TGT-9 | A player without a pending action is not affected by this listener. |
| TGT-10 | Permission is checked when the command is run, not again at the click. |

### 7.4 Choosing the side

| ID | Requirement |
|---|---|
| SIDE-1 | The side is the one the game itself would open for that player: Paper's `Sign.getInteractableSideFor`. In front of the sign's facing direction that is the front, otherwise the back. |
| SIDE-2 | The plugin does not work the side out from block data. The game's rule covers standing, wall, hanging and wall hanging signs, and stays right when the game changes it. |
| SIDE-3 | For edits submitted from the sign editor, the side reported by the sign change event is used. |

### 7.5 Disconnect

| ID | Requirement |
|---|---|
| TGT-11 | On disconnect: end any pending action or editor session, and forget the player's clipboard and history. |

---

## 8. Edit pipeline

Every text change made by command (`set`, `clear`, `cut`, `paste`, `undo`, `redo`) follows these steps. Edits from the sign editor follow section 9.

### 8.1 Steps

| Step | Requirement |
|---|---|
| PIPE-1 | Read the sign from the world. If the block is no longer a sign, stop with the outcome "sign no longer exists". |
| PIPE-2 | If the sign is waxed, handle wax as in section 10.3. |
| PIPE-3 | Record the "before" lines: all four lines of the target side. |
| PIPE-4 | Build the "staged" lines: the before lines with the staged lines replaced. Lines that are not staged stay as they are. |
| PIPE-5 | Call a sign change event carrying the block, the player, the staged lines and the side. |
| PIPE-6 | If the event is cancelled, stop with the outcome "forbidden". Nothing is saved. |
| PIPE-7 | Write the event's final lines to the sign and save it. Lines changed by other plugins are honoured. |
| PIPE-8 | Record the "after" lines from the saved sign. |
| PIPE-9 | If before and after differ, push the edit onto the player's history (section 12). `undo` and `redo` do not push. |
| PIPE-10 | Report the result (section 8.2). |
| PIPE-11 | If the sign disappears at any step, stop with the outcome "sign no longer exists". |
| PIPE-12 | Wherever lines are compared (before with after, staged with after, the lines an edit changed, the lines a cut did not empty, the lines a reply marks as changed), two lines are the same when they have the same leaves and the same click on their root, not when they are held as the same tree of components. The game, this plugin and other plugins do not all build the same tree for a line. Lines are compared as their leaves: each stretch with every style that applies to it, its own and inherited, with neighbouring text of one style joined, empty text left out and a decoration switched off counted as never set. The click on a line's root is compared by itself, because the game runs a line's click only from there: a line with no text can still hold a command. Where the comparison cannot tell, it says "different": a hover's value, a translation's arguments and a font named though it is the default are compared as they are held. The plugin builds a line of one style as one component, with no wrapper. |

The plugin's permissions decide who may run a command. Whether a given sign may be edited is decided by other plugins through the sign change event.

### 8.2 Result report

| Situation | Output |
|---|---|
| Before equals after, and staged equals after | "Sign did not change" |
| Before equals after, but staged differs from after (another plugin reverted the edit without cancelling) | "Edit forbidden" |
| Before differs from after | "Before" header, four lines; "After" header, four lines |
| Before differs from after, and staged differs from after | As above, with the "After" header variant that says another plugin modified the result |

### 8.3 Line display format

| ID | Requirement |
|---|---|
| OUT-1 | Each sign line is printed as its line number, then the line's component, so the player sees the colours as they appear on the sign. |
| OUT-2 | In a before/after report, a changed line uses the "changed before" message in the before block and the "changed after" message in the after block. Unchanged lines use the plain line message. |
| OUT-3 | An unset clipboard line uses the "unset line" message. |

---

## 9. Sign editor

### 9.1 Opening an editor session

A session starts in two ways:

- The player runs `/sign ui` and the target sign is resolved (section 7).
- The game is about to open the sign editor because the player right-clicked a sign, and the player has the `ui` permission. The plugin detects this through Paper's sign-open event.

| ID | Requirement |
|---|---|
| EDIT-1 | When the game opens the editor for a player without the `ui` permission, the plugin does nothing. The edit is a normal game edit. |
| EDIT-2 | The plugin does not decide when a right-click opens the editor. The game keeps its own rules for dyes, ink sacs, honeycomb, sneaking and waxed signs. The one exception is WAX-12: a sign whose wax is only off for another player's session stays closed. |
| EDIT-3 | On session start: remember the sign's location and side, and the editable form of the side's four lines as sent in EDIT-4. The session is the player's one waiting slot. |
| EDIT-4 | Send the player, and only that player, a client-side update of the sign that shows each line in editable form (section 6.2). The sign in the world must not change. |
| EDIT-5 | For `/sign ui`: apply WAX-10. If the game would take a submission for that sign from another player, stop with "another player is editing that sign". On a waxed sign, take the wax off for the session (WAX-12). |
| EDIT-6 | For `/sign ui`: open the editor through the Paper API on the chosen side. If another plugin refuses the opening, or it fails, end the session with its clean-up (EDIT-12) and report the failure. |

### 9.2 Submitting

When the player submits the editor, the server raises a sign change event. The plugin handles it twice.

Early handling, at the lowest priority, before other plugins:

| ID | Requirement |
|---|---|
| EDIT-7 | Read the side's four lines from the world now: this is "before". For each submitted line: if its text equals the editable form sent in EDIT-4, keep the component the sign has now, so untouched lines lose nothing. Otherwise convert the text with section 6.1. A submission is taken up once; the session moves from open to submitted. |
| EDIT-8 | Write the resulting lines into the event, so other plugins and the server see final components. |

Late handling, at monitor priority, after all other plugins:

| ID | Requirement |
|---|---|
| EDIT-9 | End the session: put the wax back if the session had it off (WAX-12), and take back the game's leave for the player to submit to the sign. The game checked both before it raised the event, so both are done before the game writes the sign. Only a submission that early handling took up is handled. |
| EDIT-10 | If the event was cancelled, report "edit forbidden" and send the player the real sign again. |
| EDIT-11 | Otherwise take before and staged from EDIT-7 and after from the event's final lines. Add a history entry when the outcome is "changed". Report as in section 8.2. |

### 9.3 Ending without a submission

| ID | Requirement |
|---|---|
| EDIT-12 | If a session ends for any other reason (cancel, replacement, disconnect, failure, EDIT-14), send the player the real sign again so the client no longer shows the editable form, put the wax back if the session had it off, and take back the game's leave for that player to submit to the sign, so a late submission is dropped and not written with its codes as text. When the game opens the editor again on the same sign by right-click, the new session keeps both. |
| EDIT-13 | A sign change event from a player with no session is ignored by the plugin. |
| EDIT-14 | Every tick, a session ends when the game would no longer take its player's submission: the player is too far from the sign, the sign is gone, or another player has it open. The player is told the session ended. No event reports any of these, so the plugin asks the sign. |

---

## 10. Wax

### 10.1 `wax` and `unwax`

| ID | Requirement |
|---|---|
| WAX-1 | Both need a target sign and follow section 7. |
| WAX-2 | If the sign is already in the requested state, report "sign did not change". |
| WAX-3 | Otherwise set the wax state and save the sign. |
| WAX-4 | On success report "wax applied" or "wax removed". |
| WAX-5 | On success play the game's own feedback at the sign for everyone nearby: the wax-on particle and sound for waxing, the wax-off particle and sound for unwaxing. |
| WAX-6 | `/sign wax` needs no honeycomb and consumes nothing. |
| WAX-7 | Wax changes are not recorded in history. |
| WAX-8 | Waxing with a honeycomb item by right-click stays the game's own behaviour. |

### 10.2 Reading waxed signs

| ID | Requirement |
|---|---|
| WAX-9 | `copy` only reads. It works on waxed signs without any wax permission. |

### 10.3 Editing a waxed sign

Applies to every text edit: `set`, `clear`, `cut`, `paste`, `undo`, `redo` and `/sign ui`.

| ID | Requirement |
|---|---|
| WAX-10 | If the target sign is waxed and the player lacks `signeditor.command.wax.bypass`, stop with the outcome "may not edit waxed signs". |
| WAX-11 | If the player has that permission, carry out the edit with the wax left on. Wax stops a player's own editing in the game; it does not stop the plugin writing the text. Other plugins see a waxed sign throughout. |
| WAX-12 | The sign editor is the one exception. The game refuses what a player submits to a waxed sign, so an editor session has the wax off from opening until the session ends: at a submission, whether it was saved or rejected, and on every other exit of EDIT-12. A session the game starts by right-click on the sign the player already has open keeps the wax off. This needs no further permission. While the wax is off this way the sign still counts as waxed: WAX-10 applies to everyone, `/sign wax` says it is already waxed, another player's right-click does not open the game's editor, and `/sign unwax` removes the wax for good. |
| WAX-13 | A sign that was not waxed before the edit is never waxed by an edit. |
| WAX-14 | The `wax` and `unwax` permissions only govern the `/sign wax` and `/sign unwax` commands. They play no part in text edits. |

---

## 11. Clipboard

| ID | Requirement |
|---|---|
| CLIP-1 | Each player has one clipboard. It holds up to four line components, each tied to its line number. A line can be unset. |
| CLIP-2 | `copy`: store the selected lines of the target side as they are. With no selection, all four lines. Unselected lines are unset. |
| CLIP-3 | `copy` does not change the sign, calls no event and is not recorded in history. |
| CLIP-4 | `copy` output: a "lines copied" header and the four clipboard lines (section 8.3). |
| CLIP-5 | `cut`: store the selected lines as in `copy`, stage an empty line for each, and run the edit pipeline. With no selection, all four lines. |
| CLIP-6 | `cut` replaces the clipboard only if the edit was not rejected. |
| CLIP-7 | `cut` output: a "lines cut" header and the four clipboard lines. It does not print a before/after report. |
| CLIP-8 | If, after `cut`, any selected line on the sign is not empty because another plugin changed the result, also print the "After, modified by another plugin" header followed by each such line. |
| CLIP-9 | `paste` with an empty clipboard replies "clipboard is empty". This is checked when the command is run, before targeting. |
| CLIP-10 | `paste` stages each set clipboard line onto the same line number of the target side and runs the edit pipeline. Unset clipboard lines leave the sign's lines alone. |
| CLIP-11 | The clipboard keeps its content after `paste`. Each `copy` or `cut` replaces it. |
| CLIP-12 | The clipboard is not tied to a sign, side or world. |

---

## 12. Undo and redo

| ID | Requirement |
|---|---|
| HIST-1 | Each player has one history, shared across all signs. It has no size limit and lives only for the player's session. |
| HIST-2 | An entry is added only when an edit changed the sign's text. Each entry remembers the sign's location, the side, which lines were staged, their staged components, and the four lines before the edit. |
| HIST-3 | Adding an entry discards every entry that could have been redone. |
| HIST-4 | `undo` and `redo` need no target. They act on the sign recorded in the entry, wherever the player is. |
| HIST-5 | `undo`: for each line the entry staged, write back the component it had before the entry was applied. Other lines are not touched. Then move the history position back by one. |
| HIST-6 | `redo`: write the entry's staged components again. Then move the history position forward by one. |
| HIST-7 | Both run through the edit pipeline: the sign must still exist, wax rules apply, the sign change event is called, and a before/after report is printed. The "before" lines in the report are the sign's lines at that moment. |
| HIST-8 | When an entry is redone, it records the sign's lines at that moment as its new "before", so undoing it again restores what was there just before the redo. |
| HIST-9 | If the operation is rejected or fails, the history position does not move. |
| HIST-10 | With nothing to undo or redo, reply "nothing to undo" or "nothing to redo". |
| HIST-11 | Only text is restored. Dye colour, glow, wax, sign material and orientation are never changed. |
| HIST-12 | An entry still works if the sign was replaced by another sign at the same position, even of a different wood type. |

---

## 13. Suggestions (tab completion)

Brigadier provides subcommand completion and hides subcommands the player may not use. The plugin adds the suggestions below.

| ID | Requirement |
|---|---|
| TAB-1 | First argument: besides subcommands, suggest line selections for the shorthand form, only if the player has the `set` or `clear` permission. |
| TAB-2 | `<lines>` argument of `set`, `clear`, `copy` and `cut`: suggest line selections. |
| TAB-3 | Line selection suggestions: (a) nothing typed: `1`, `2`, `3`, `4`. (b) a valid selection typed: the same text with `,` appended if any line is still unselected, and with `-` appended if a range could continue. (c) text ending in `-`: each possible range end above the range start, up to 4, stopping before a line already selected by an earlier item. (d) text ending in `,`: one suggestion per line not yet selected by earlier items. (e) invalid text: nothing. |
| TAB-4 | Once a selection covers all four lines, suggest nothing more. |
| TAB-5 | `<text>` argument of `set`, including the shorthand form: if the player is looking at a sign within reach, suggest the editable form of each selected line on the side facing the player, keeping only lines that start with what is typed so far. Otherwise suggest nothing. |
| TAB-6 | `<page>` argument of `help`: suggest each page number when the sender has more than one page. |
| TAB-7 | Suggestion code does no file or network work, and never raises an error. |

| Typed after `/sign ` | Plugin suggestions |
|---|---|
| (nothing) | `1`, `2`, `3`, `4`, beside the permitted subcommands |
| `set ` | `1`, `2`, `3`, `4` |
| `set 3` | `3-`, `3,` |
| `set 2-` | `2-3`, `2-4` |
| `1,` | `1,2`, `1,3`, `1,4` |
| `set 4,1-` | `4,1-2`, `4,1-3` |
| `set 1-2,3,3,3,` | `1-2,3,3,3,4` |
| `copy 1-2` | `1-2,` |
| `set 1-4` | none |
| `clear 5` | none |

---

## 14. Permissions

There are 17 permission nodes. All are declared in `paper-plugin.yml` with a description and a default of `op`. Every node is treated as a staff tool, because editing an existing sign changes someone else's build. Operators grant nodes to players as they see fit.

| Node | Grants |
|---|---|
| `signeditor.command.*` | Every node below, as their parent. |
| `signeditor.command.help` | `/sign help`, and `/sign` with no arguments |
| `signeditor.command.ui` | `/sign ui`, and plugin handling of the game's right-click editor (section 9.1) |
| `signeditor.command.set` | `/sign set` and its shorthand |
| `signeditor.command.clear` | `/sign clear` and its shorthand |
| `signeditor.command.cancel` | `/sign cancel` |
| `signeditor.command.status` | `/sign status` |
| `signeditor.command.copy` | `/sign copy` |
| `signeditor.command.cut` | `/sign cut` |
| `signeditor.command.paste` | `/sign paste` |
| `signeditor.command.undo` | `/sign undo` |
| `signeditor.command.redo` | `/sign redo` |
| `signeditor.command.wax` | `/sign wax` |
| `signeditor.command.wax.bypass` | Skips the wax check for text edits: the player may edit the text of a waxed sign (section 10.3) |
| `signeditor.command.unwax` | `/sign unwax` |
| `signeditor.command.version` | `/sign version` |
| `signeditor.command.reload` | `/sign reload` |

| ID | Requirement |
|---|---|
| PERM-1 | A subcommand is available only to senders with its node. |
| PERM-2 | The permission check on a command node only reads the permission. It does no other work. |
| PERM-3 | Help and suggestions only reveal subcommands the sender may use. |

---

## 15. Settings

| ID | Requirement |
|---|---|
| CFG-1 | The plugin has no settings file and no configurable behaviour. |
| CFG-2 | The only operator-editable file is the message file (section 16). |

---

## 16. Messages

### 16.1 Rules

| ID | Requirement |
|---|---|
| MSG-0 | Messages are held in the message container from the team's shared infrastructure library, which is shaded into the plugin. |
| MSG-1 | Every text a player or operator reads in chat comes from `messages.yml` in the data folder, written in MiniMessage. No such text is written in code. |
| MSG-2 | There is one message file and one language per server. Operators translate by editing the file. |
| MSG-3 | Each key has one named constant in code. A test checks, in both directions, that every constant has a key in the bundled file and every bundled key has a constant. |
| MSG-4 | On load, keys missing from the operator's file are filled in memory from the bundled file. The operator's wording wins. Nothing is written back to the operator's file. |
| MSG-5 | The bundled file is copied to the data folder only when absent. A reference copy is written to `defaults/messages.yml` on every start. |
| MSG-6 | Values known only at run time (typed input, numbers, version, exception text) are inserted as plain text. They are never parsed as MiniMessage. |
| MSG-7 | Sign lines are inserted as components, so they keep their formatting and nothing else from them is parsed. |
| MSG-8 | Text that differs by case has one key per case. Sentences are never assembled in code. |
| MSG-9 | A message that stands alone starts with the `<prefix>` placeholder. Rows inside a listing do not. |
| MSG-10 | The file's header comment documents the colour vocabulary: green for something that happened, red for something that did not, yellow for a state, gold for the thing acted on, white for a live value or a command to type, grey for a hint, dark grey for structure. |
| MSG-12 | Tests that check wording load the bundled `messages.yml` from the classpath, never a hand-built copy. |
| MSG-11 | Each key in the bundled file has a comment listing its placeholders. |

### 16.2 Catalogue

The bundled file defines these 62 keys.

| Key | Purpose | Placeholders |
|---|---|---|
| `prefix` | Prefix shown on stand-alone lines | |
| `common.players-only` | Sender is not a player | |
| `common.error` | Unexpected failure; details are in the server log | |
| `help.header` | Help header with paging | `<page>`, `<pages>` |
| `help.header-single` | Help header for a single page | |
| `help.usage.help` | Help entry for `help` | |
| `help.usage.ui` | Help entry for `ui` | |
| `help.usage.set` | Help entry for `set` | |
| `help.usage.clear` | Help entry for `clear` | |
| `help.usage.cancel` | Help entry for `cancel` | |
| `help.usage.status` | Help entry for `status` | |
| `help.usage.copy` | Help entry for `copy` | |
| `help.usage.cut` | Help entry for `cut` | |
| `help.usage.paste` | Help entry for `paste` | |
| `help.usage.undo` | Help entry for `undo` | |
| `help.usage.redo` | Help entry for `redo` | |
| `help.usage.wax` | Help entry for `wax` | |
| `help.usage.unwax` | Help entry for `unwax` | |
| `help.usage.version` | Help entry for `version` | |
| `help.usage.reload` | Help entry for `reload` | |
| `target.right-click-sign` | Instruction: right-click a sign to apply the action | |
| `pending.cancelled` | Pending action or session cancelled | |
| `pending.none-to-cancel` | Nothing to cancel | |
| `edit.unchanged` | Sign did not change | |
| `edit.forbidden` | Edit rejected or reverted by another plugin | |
| `edit.sign-gone` | Sign no longer exists | |
| `edit.editor-failed` | The sign editor could not be opened | |
| `edit.before-header` | "Before" header | |
| `edit.after-header` | "After" header | |
| `edit.after-header-modified` | "After" header, noting another plugin modified the result | |
| `edit.line` | One sign line | `<number>`, `<text>` |
| `edit.line-changed-before` | A changed line in a "before" block | `<number>`, `<text>` |
| `edit.line-changed-after` | A changed line in an "after" block | `<number>`, `<text>` |
| `edit.line-unset` | An unset clipboard line | `<number>` |
| `selection.not-a-number` | Line selection: not a number | `<input>` |
| `selection.out-of-range` | Line selection: number out of range | `<min>`, `<max>`, `<input>` |
| `selection.reversed-range` | Line selection: lower bound above upper bound | `<low>`, `<high>` |
| `selection.malformed-range` | Line selection: malformed range | `<input>` |
| `clipboard.copied-header` | "Lines copied" header | |
| `clipboard.cut-header` | "Lines cut" header | |
| `clipboard.empty` | Paste with nothing in the clipboard | |
| `history.nothing-to-undo` | Nothing to undo | |
| `history.nothing-to-redo` | Nothing to redo | |
| `wax.applied` | Wax applied | |
| `wax.removed` | Wax removed | |
| `wax.forbidden-waxed` | May not edit the text of waxed signs | |
| `status.history` | Undo and redo counts, worded so no plural form is needed | `<undos>`, `<redos>` |
| `status.pending` | Pending action line | `<action>` |
| `status.pending-none` | No pending action | |
| `status.pending-hint` | Hint: right-click a sign to apply | |
| `status.clipboard-header` | Clipboard header, followed by four lines | |
| `status.clipboard-empty` | Clipboard is empty | |
| `action.copy` | Action name: copy sign text | |
| `action.cut` | Action name: cut sign text | |
| `action.paste` | Action name: paste lines from clipboard | |
| `action.change-text` | Action name: change sign text | |
| `action.open-editor` | Action name: open sign editor | |
| `action.wax` | Action name: apply wax to sign | |
| `action.unwax` | Action name: remove wax from sign | |
| `version.info` | Plugin version | `<version>` |
| `reload.success` | Messages reloaded | |
| `reload.failed` | Reload failed; previous messages kept | |

---

## 17. Error handling

| Situation | Reply | Log |
|---|---|---|
| No permission for the subcommand | The command system's own rejection | |
| Invalid line selection | `selection.*` as a syntax error | |
| Sender is not a player | `common.players-only` | |
| Waxed sign, no bypass permission | `wax.forbidden-waxed` | |
| Target sign removed or replaced by another block | `edit.sign-gone` | |
| Sign editor could not be opened | `edit.editor-failed` | Warning with the cause |
| `paste` with empty clipboard | `clipboard.empty` | |
| `undo` or `redo` with nothing available | `history.nothing-to-undo` or `history.nothing-to-redo` | |
| `cancel` with nothing pending | `pending.none-to-cancel` | |
| Reload failed | `reload.failed` | Warning with the cause |
| Any other failure | `common.error` | Severe, with the stack trace |

| ID | Requirement |
|---|---|
| ERR-1 | Failures in event handlers are reported to the affected player in the same way as failures in commands. |
| ERR-2 | A failure during an editor session ends the session with its clean-up (EDIT-12). |
| ERR-3 | An unexpected failure while handling a sign editor submission cancels that submission. |

---

## 18. Plugin life cycle

| Phase | Requirement |
|---|---|
| Enable | 1. Load messages (section 16). On failure, disable. 2. Create empty per-player stores. 3. Register the command. 4. Register the event listeners. |
| Reload | As in section 4.11. Commands and listeners are not re-registered. |
| Disable | End every pending action and editor session with its clean-up. Shut down the background executor (THR-6). Write nothing to the operator's files. |

Events the plugin listens to:

| Event | Priority | Purpose |
|---|---|---|
| Player interacts with a block | Highest | Complete pending actions (section 7.3) |
| Sign editor about to open | Lowest | Refuse a right-click on a sign whose wax is only off for another player's session (WAX-12). Lowest, so every other plugin sees the opening as refused. |
| Sign editor about to open | Monitor | Start a session for right-click edits (section 9.1). Monitor, because the plugin must know whether another plugin cancelled the opening, and it changes nothing in the event. |
| Sign change | Lowest | Convert submitted lines (EDIT-7, EDIT-8) |
| Sign change | Monitor | Record and report the result (EDIT-9 to EDIT-11) |
| Player quits | Normal | Forget player state (TGT-11) |

---

## 19. Build, test and release

### 19.1 Build scaffold

| ID | Requirement |
|---|---|
| BUILD-1 | The project is a single Gradle project with group id `com.minecraftcitiesnetwork`, built with the Kotlin DSL. |
| BUILD-2 | A `buildSrc` convention plugin named `signeditor-conventions` sets the Java toolchain and release level, UTF-8, JUnit 5 and Checkstyle. |
| BUILD-3 | Every dependency and tool version lives in `gradle/libs.versions.toml`. No build script holds a version literal. |
| BUILD-4 | The project version lives in the root `gradle.properties` and nowhere else. It is expanded into `paper-plugin.yml` at build time. |
| BUILD-5 | Bundled libraries, including the shared infrastructure library and Configurate, are shaded. They are relocated under `com.minecraftcitiesnetwork.signeditor.libraries` through a second `buildSrc` convention, `signeditor-shared-relocation`. No relocation line lives in the project's own build script. |
| BUILD-6 | The Shadow plugin comes from `buildSrc`, with its version read from the catalog. |
| BUILD-7 | The `runServer` task starts a local Paper 26.3 server with the plugin installed. |
| BUILD-8 | `paper-api` is a compile-only dependency and also a test-runtime dependency. JetBrains annotations are compile-only. |
| BUILD-9 | Checkstyle and an `.editorconfig` are part of the scaffold. Checkstyle runs in the `check` task, so `build` fails on a violation. No automatic formatter is added. |
| BUILD-10 | A starter `CLAUDE.md` records the build commands, the Java and Minecraft versions and the package layout. |

### 19.2 Testing strategy

| ID | Requirement |
|---|---|
| TEST-1 | Tests use JUnit 5, live under `src/test/java` and run with `./gradlew test`. |
| TEST-2 | Tests use hand-written fakes and the seams of ARCH-3 first: a fake `SignAccess` holding sign lines and wax state in memory, a fake `SignTargeter`, a recording audience, and `Runnable::run` for every executor. |
| TEST-3 | Mockito is a fallback for a server type that cannot be avoided. MockBukkit is not used. No test builds a server event or a player. |
| TEST-4 | Rule tests assert on the case of a sealed result, not on wording. |
| TEST-5 | Test names state the behaviour. Assertions are qualified, with no static imports. |
| TEST-6 | Two guard tests exist: the message key check of MSG-3 in both directions, and that the bundled `messages.yml` parses. |

Covered by unit tests:

| Area | What is tested |
|---|---|
| Line selection | Every example and every error of section 5 |
| Suggestions | Every row of the table in section 13 |
| Text formatting | Every row of both tables in section 6, and the round trip of FMT-12 |
| Help | Paging, permission filtering, last-page clamp |
| Edit pipeline | Each `EditResult` case, including "reverted by another plugin" and "sign gone" |
| Wax | Bypass allowed and refused; wax left on through success, rejection and failure; an editor session's wax put back on every exit path |
| Clipboard | Copy, cut, paste, unset lines, clipboard kept after paste |
| History | Push discards redo; undo and redo positions; position unchanged on failure; HIST-8 |
| Editor session logic | Untouched lines keep their component (EDIT-7); clean-up on every exit path |
| Messages | MSG-3, and MSG-4 with an operator file that changes one message and omits another |
| Reload | Success swaps; a broken file keeps the previous messages |

Covered by live-server tests, which run against a real Paper server with bot players (`./gradlew plugwrightTest`). They are a separate task and never part of `build`. The bots right-click and use the sign editor like a client; the server places and turns them:

- The plugin enables; console commands; reload.
- Command registration, aliases, permissions, and the completions a client receives.
- Real standing signs: text and colours written to either side, wax state, the before and after report.
- Ray-trace targeting and completing a pending action by right-click.
- Copy, cut, paste, undo and redo on a real sign, and a sign that was removed.
- The sign editor opened by command and by right-click: the sign-open hook, the client-side preview in editable form, the submit round trip, the real sign put back, and wax restored.

Verified by hand on a server started with `runServer`, and reported as manually verified, not as covered:

- Wax particles and sounds.
- Side selection against wall, hanging and wall hanging signs.
- A newly placed sign keeps plain game behaviour.
- A player who holds a single permission node.
- That another plugin cancelling the sign change event stops an edit.

### 19.3 CI and release

| ID | Requirement |
|---|---|
| REL-1 | `build.yml` runs on a push to `main`, `master` or `develop`, on every pull request and on manual dispatch. |
| REL-2 | It runs `./gradlew build`, so tests and Checkstyle run in CI. It uploads the plugin jar as an artefact kept for 14 days. |
| REL-3 | It installs the JDK that the Gradle toolchain names. |
| REL-4 | It has read-only repository permissions and a concurrency group that cancels a superseded run. |
| REL-5 | `release.yml` runs when a GitHub release is published. It fails if the tag differs from the version in `gradle.properties` or the version is a snapshot, runs `./gradlew build`, and attaches the plugin jar to the release. Nothing is published to a Maven repository, because nothing in this project is for other plugins to compile against. |
| REL-6 | Development builds carry `-SNAPSHOT`. A release is: set the release version, commit, tag, publish a GitHub release. The next commit opens the next snapshot. |
| REL-7 | The tag is the bare version with no `v` prefix. |
| REL-8 | Version bumps count operators as consumers. Renaming or removing a command, a permission node or a message key is a major version. A new command, node or key is a minor version. A fix or a wording change is a patch. The highest bump among the queued changes wins. |
| REL-9 | The notes of each release list every message key and permission node it adds, renames or removes. |
| REL-10 | User documentation covers: installation, commands, shorthand, formatting codes with examples, line selection with examples, permissions, editing messages, and how other plugins can veto edits. |

---

## 20. Decisions and their reasons

The project owner settled the first six. The rest are design choices made in this document. Each entry says why, and when to look at it again.

| # | Decision | Reason | Revisit when |
|---|---|---|---|
| D-1 | Name `SignEditor`, permission root `signeditor` | Owner's choice | Never; a rename is a major version |
| D-2 | Group id `com.minecraftcitiesnetwork` | Owner's choice | Never |
| D-3 | Single project | No other plugin compiles against this one | Another plugin needs an API from it |
| D-4 | Messages through the shared infrastructure library (MSG-0) | Same container as the team's other plugins | The library drops or changes the container |
| D-5 | One language per server (MSG-2) | Matches the team's message convention; operators translate the one file | A server needs a language per player |
| D-6 | No cap on history (HIST-1) | History lives only for a session and entries are small | Memory use by history is ever measured as a problem |
| D-7 | Players type `&` codes, never MiniMessage (FMT-9) | MiniMessage from players could put click actions on signs | Never, unless input is filtered to a safe tag set |
| D-8 | One validation event, the sign change event (section 8.1) | It is the stable contract for sign edits. Faking break and place events misleads other plugins | A widely used protection plugin ignores sign change events |
| D-9 | No settings file (section 15) | The plugin has one behaviour, so there is nothing to configure | A behaviour needs a per-server choice |
| D-10 | Reload by command, no file watcher | Explicit, and needs no thread that runs all the time | Never |
| D-11 | The game decides when a right-click opens the editor (EDIT-2) | Copying the game's item rules would break whenever the game changes them | Never |
| D-12 | Every permission defaults to `op` (section 14) | Editing an existing sign changes someone else's build, so the operator opts players in | A server wants players to edit their own signs by default |
| D-13 | A separate bypass node for waxed signs, and a text edit never leaves a sign unwaxed (section 10.3) | Wax is not text. A text edit that leaves a sign unwaxed is a surprise | Never |
| D-14 | Subcommand names are exact and lower case (CMD-4) | Brigadier literals work this way, and the client completes them | Never |

---

## 21. Known limitations

These are deliberately not solved.

| # | Limitation | Consequence |
|---|---|---|
| L-1 | One language per server | Every player reads the same wording. |
| L-2 | The editable form only expresses text, colour and five styles | A line that a player changes in the editor loses click actions, hover text and other component features. Lines the player leaves alone keep them (EDIT-7). |
| L-3 | Per-player state is in memory | Clipboard, history and pending actions are lost on disconnect and on restart. |
| L-4 | Undo and redo act on a location, not on a particular sign | If a different sign now stands at that position, its text is overwritten (HIST-12). |
| L-5 | A pending action never expires | It stays until the player right-clicks a sign, cancels, starts another action or leaves. |
| L-6 | A client is not told to close its editor | When a session ends without a submission (EDIT-12, EDIT-14) the editor screen stays open on the client until the player closes it. What they then submit is dropped by the game. |
| L-7 | Protection depends on other plugins handling the sign change event | A protection plugin that only checks block breaking and placing does not stop sign edits. |
| L-8 | Wax is removed for the length of an editor session (WAX-12) | While a player with the bypass has a waxed sign open in the editor, other plugins and players see it as unwaxed. If the server crashes or is killed in that time, the sign stays unwaxed; a normal stop ends every session and puts the wax back. Storing the removal on the sign and repairing it when a chunk loads would close this, at a cost on every chunk load, for a case that needs a crash in the seconds an editor is open. |
| L-9 | Folia is not supported | The plugin assumes one main thread. |
| L-10 | The design relies on two Paper API features: an event raised before the sign editor opens (`PlayerOpenSignEvent`), and opening the editor on a chosen side (`HumanEntity.openSign`) | Both were confirmed in the Paper 26.3 API. If a later Paper version removes either, section 9 must be redesigned. |
