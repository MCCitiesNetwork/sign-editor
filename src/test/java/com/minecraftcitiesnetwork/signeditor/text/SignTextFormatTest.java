package com.minecraftcitiesnetwork.signeditor.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SignTextFormatTest {

    private static Component run(String text, TextColor colour, TextDecoration... styles) {
        return Component.text(text, colour, styles);
    }

    private static Component runs(Component... runs) {
        return Component.text().append(runs).build();
    }

    // What a player types, to a component. A line of one style is that one run; more are children of an
    // empty text.

    @Test
    void aColourCodeColoursTheTextAfterIt() {
        Assertions.assertEquals(run("HELLO", NamedTextColor.AQUA), SignTextFormat.toComponent("&bHELLO"));
    }

    @Test
    void codesIgnoreCase() {
        Assertions.assertEquals(run("Hello", NamedTextColor.GREEN), SignTextFormat.toComponent("&AHello"));
        Assertions.assertEquals(run("x", null, TextDecoration.BOLD), SignTextFormat.toComponent("&Lx"));
    }

    @Test
    void aResetClearsColourAndStyles() {
        Assertions.assertEquals(runs(run("Bold ", null, TextDecoration.BOLD), run("plain", null)),
                SignTextFormat.toComponent("&lBold &rplain"));
    }

    @Test
    void everyStyleCodeSetsItsStyle() {
        Assertions.assertEquals(run("x", null, TextDecoration.OBFUSCATED), SignTextFormat.toComponent("&kx"));
        Assertions.assertEquals(run("x", null, TextDecoration.STRIKETHROUGH), SignTextFormat.toComponent("&mx"));
        Assertions.assertEquals(run("x", null, TextDecoration.UNDERLINED), SignTextFormat.toComponent("&nx"));
        Assertions.assertEquals(run("x", null, TextDecoration.ITALIC), SignTextFormat.toComponent("&ox"));
    }

    @Test
    void aColourCodeClearsEarlierStyles() {
        Assertions.assertEquals(run("X", NamedTextColor.RED), SignTextFormat.toComponent("&l&cX"));
        Assertions.assertEquals(run("X", NamedTextColor.RED, TextDecoration.BOLD), SignTextFormat.toComponent("&c&lX"));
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
        Assertions.assertEquals(run("Color", TextColor.color(0xF0F0F0)), SignTextFormat.toComponent("&#f0f0f0Color"));
    }

    @Test
    void threeHexDigitsAreDoubled() {
        Assertions.assertEquals(run("Text", TextColor.color(0x0088FF)), SignTextFormat.toComponent("&#08FText"));
    }

    @Test
    void hexColoursAreReadBeforeSingleCodes() {
        // "&#abcdef" is one colour, not "&#abc" followed by "def".
        Assertions.assertEquals(run("x", TextColor.color(0xABCDEF)), SignTextFormat.toComponent("&#abcdefx"));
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

    // A component, to what a player would type.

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

    // The round trip.

    @ParameterizedTest
    @ValueSource(strings = {
        "", "plain", "&bHELLO", "&lBold &rplain", "a\\&b", "x\\&y", "Arts & Crafts", "Arts&Crafts", "&#f0f0f0Color",
        "&#08FText", "\\&#abcabc", "\\&#abc", "&c&lA&9B&r C", "&k&l&m&n&oAll", "&#123456a&#123456b", "\\\\&c"})
    void editableFormConvertsBackToAnEqualComponent(String input) {
        Component line = SignTextFormat.toComponent(input);

        Assertions.assertEquals(line, SignTextFormat.toComponent(SignTextFormat.toEditable(line)));
    }

    @Test
    void textThatDiffersOnlyInWhatTheCodesCannotSayIsTypedAsOneStretch() {
        Component line = Component.text().append(Component.text("a", NamedTextColor.RED))
                .append(Component.text("b", NamedTextColor.RED).clickEvent(ClickEvent.runCommand("/shop"))).build();

        Assertions.assertEquals("&cab", SignTextFormat.toEditable(line));
    }

    @Test
    void aCodeThatChangesNothingStartsNoNewStretch() {
        Assertions.assertEquals(run("ab", NamedTextColor.RED), SignTextFormat.toComponent("&ca&cb"));
        Assertions.assertEquals(run("ab", NamedTextColor.RED), SignTextFormat.toComponent("&ca&r&cb"));
    }
}
