package com.minecraftcitiesnetwork.signeditor.text;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.format.TextFormat;
import net.kyori.adventure.text.serializer.legacy.CharacterAndFormat;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Converts between the ampersand codes players type and sign line components.
 *
 * <p>Player input only ever becomes text, colour and the five styles. It is never read as MiniMessage, so a
 * player cannot put a click action or hover text on a sign.
 */
public final class SignTextFormat {

    // The game's own code letter for each named colour and style. Reset is left out: it is no colour or style.
    private static final Map<TextFormat, Character> CODES = CharacterAndFormat.defaults().stream()
            .filter(code -> code.format() instanceof NamedTextColor || code.format() instanceof TextDecoration)
            .collect(Collectors.toUnmodifiableMap(CharacterAndFormat::format, CharacterAndFormat::character));
    private static final char RESET = CharacterAndFormat.RESET.character();
    private static final int HEX_LONG = 6;
    private static final int HEX_SHORT = 3;

    /** A stretch of text with one colour and one set of styles. */
    private record Run(@NotNull String text, @Nullable TextColor colour, @NotNull Set<TextDecoration> styles) {

        boolean sameFormat(@Nullable TextColor otherColour, @NotNull Set<TextDecoration> otherStyles) {
            return Objects.equals(this.colour, otherColour) && this.styles.equals(otherStyles);
        }
    }

    private SignTextFormat() {
    }

    /** Reads what a player typed. */
    public static @NotNull Component toComponent(@NotNull String input) {
        List<Run> runs = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        TextColor colour = null;
        Set<TextDecoration> styles = EnumSet.noneOf(TextDecoration.class);
        int index = 0;
        while (index < input.length()) {
            char current = input.charAt(index);
            if (current == '\\' && index + 1 < input.length() && input.charAt(index + 1) == '&'
                    && codeLengthAt(input, index + 1) > 0) {
                // An escaped code: drop the backslash, keep the ampersand as text.
                text.append('&');
                index += 2;
                continue;
            }
            int codeLength = current == '&' ? codeLengthAt(input, index) : 0;
            if (codeLength == 0) {
                text.append(current);
                index++;
                continue;
            }
            addRun(runs, text, colour, styles);
            if (codeLength > 1) {
                // TextColor reads both hex forms, doubling the digits of the short one.
                colour = TextColor.fromCSSHexString(input.substring(index + 1, index + 1 + codeLength));
                styles = EnumSet.noneOf(TextDecoration.class);
            } else {
                LegacyFormat format = Objects.requireNonNull(
                        LegacyComponentSerializer.parseChar(input.charAt(index + 1)));
                if (format.decoration() != null) {
                    styles = EnumSet.copyOf(styles);
                    styles.add(format.decoration());
                } else {
                    // As in the game's own codes, a colour clears the styles set before it, and so does reset.
                    colour = format.color();
                    styles = EnumSet.noneOf(TextDecoration.class);
                }
            }
            index += 1 + codeLength;
        }
        addRun(runs, text, colour, styles);
        return build(runs);
    }

    /** Writes a sign line the way a player would type it. Features the codes cannot express are left out. */
    public static @NotNull String toEditable(@NotNull Component line) {
        List<Run> runs = new ArrayList<>();
        flatten(line, Style.empty(), runs);
        StringBuilder editable = new StringBuilder();
        TextColor colour = null;
        Set<TextDecoration> styles = EnumSet.noneOf(TextDecoration.class);
        for (Run run : runs) {
            if (!run.sameFormat(colour, styles)) {
                boolean onlyAddsStyles = Objects.equals(run.colour(), colour)
                        && run.styles().containsAll(styles);
                if (!onlyAddsStyles) {
                    editable.append(colourCode(run.colour()));
                    styles = EnumSet.noneOf(TextDecoration.class);
                }
                // A set of styles is walked in the order the game lists them: k, l, m, n, o.
                for (TextDecoration style : run.styles()) {
                    if (!styles.contains(style)) {
                        editable.append('&').append(CODES.get(style));
                    }
                }
                colour = run.colour();
                styles = run.styles();
            }
            appendEscaped(editable, run.text());
        }
        return editable.toString();
    }

    /**
     * How many characters after the ampersand at {@code index} form a code: 7 for a six-digit hex colour, 4 for
     * a three-digit one, 1 for a colour, style or reset letter, and 0 when the ampersand is plain text.
     */
    private static int codeLengthAt(@NotNull String input, int index) {
        if (index + 1 >= input.length()) {
            return 0;
        }
        char next = input.charAt(index + 1);
        if (next == '#') {
            // The long form is tried first, so "&#abcdef" is one colour.
            if (isHex(input, index + 2, HEX_LONG)) {
                return 1 + HEX_LONG;
            }
            return isHex(input, index + 2, HEX_SHORT) ? 1 + HEX_SHORT : 0;
        }
        return LegacyComponentSerializer.parseChar(next) != null ? 1 : 0;
    }

    private static boolean isHex(@NotNull String input, int from, int length) {
        if (from + length > input.length()) {
            return false;
        }
        for (int index = from; index < from + length; index++) {
            if (!HexFormat.isHexDigit(input.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private static void addRun(@NotNull List<Run> runs, @NotNull StringBuilder text, @Nullable TextColor colour,
                               @NotNull Set<TextDecoration> styles) {
        if (text.isEmpty()) {
            return;
        }
        addRun(runs, text.toString(), colour, styles);
        text.setLength(0);
    }

    private static void addRun(@NotNull List<Run> runs, @NotNull String text, @Nullable TextColor colour,
                               @NotNull Set<TextDecoration> styles) {
        if (!runs.isEmpty() && runs.getLast().sameFormat(colour, styles)) {
            Run last = runs.removeLast();
            runs.add(new Run(last.text() + text, colour, styles));
        } else {
            runs.add(new Run(text, colour, styles));
        }
    }

    // One fixed shape, so two inputs that look the same give equal components.
    private static @NotNull Component build(@NotNull List<Run> runs) {
        if (runs.isEmpty()) {
            return Component.empty();
        }
        if (runs.size() == 1 && runs.getFirst().sameFormat(null, Set.of())) {
            return Component.text(runs.getFirst().text());
        }
        TextComponent.Builder line = Component.text();
        for (Run run : runs) {
            line.append(Component.text(run.text(), run.colour(), run.styles()));
        }
        return line.build();
    }

    private static void flatten(@NotNull Component component, @NotNull Style inherited, @NotNull List<Run> runs) {
        Style style = component.style().merge(inherited, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
        if (component instanceof TextComponent text && !text.content().isEmpty()) {
            Set<TextDecoration> styles = EnumSet.noneOf(TextDecoration.class);
            for (TextDecoration decoration : TextDecoration.values()) {
                if (style.decoration(decoration) == TextDecoration.State.TRUE) {
                    styles.add(decoration);
                }
            }
            addRun(runs, text.content(), style.color(), styles);
        }
        for (Component child : component.children()) {
            flatten(child, style, runs);
        }
    }

    private static @NotNull String colourCode(@Nullable TextColor colour) {
        if (colour == null) {
            return "&" + RESET;
        }
        if (colour instanceof NamedTextColor) {
            return "&" + CODES.get(colour);
        }
        return "&" + colour.asHexString().toUpperCase(Locale.ROOT);
    }

    private static void appendEscaped(@NotNull StringBuilder editable, @NotNull String text) {
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) == '&' && codeLengthAt(text, index) > 0) {
                editable.append('\\');
            }
            editable.append(text.charAt(index));
        }
    }
}
