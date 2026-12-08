package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignLinesTest {

    private static final Component FLAT = Component.text("-=+=-", null, TextDecoration.BOLD);
    private static final Component NESTED = Component.text().append(FLAT).build();

    @Test
    void theSameLineBuiltAsADifferentTreeIsTheSameLine() {
        Assertions.assertNotEquals(FLAT, NESTED);
        Assertions.assertTrue(SignLines.same(FLAT, NESTED));
        Assertions.assertTrue(SignLines.same(FLAT, Component.text().append(Component.text("-=", null, TextDecoration.BOLD))
                .append(Component.text("+=-", null, TextDecoration.BOLD)).build()));
    }

    @Test
    void aLineOfTwoStylesIsTheSameWhereverItsStylesSit() {
        Component siblings = Component.text().append(Component.text("a", NamedTextColor.RED))
                .append(Component.text("b", NamedTextColor.RED, TextDecoration.BOLD)).build();
        Component parentAndChild = Component.text("a", NamedTextColor.RED)
                .append(Component.text("b", null, TextDecoration.BOLD));
        Component colourOnTheRoot = Component.text().color(NamedTextColor.RED).append(Component.text("a"))
                .append(Component.text("b", null, TextDecoration.BOLD)).build();

        Assertions.assertTrue(SignLines.same(siblings, parentAndChild));
        Assertions.assertTrue(SignLines.same(siblings, colourOnTheRoot));
    }

    @Test
    void aStyleSwitchedOffIsTheSameAsOneNeverSet() {
        Assertions.assertTrue(SignLines.same(Component.text("a"),
                Component.text("a").decoration(TextDecoration.ITALIC, false)));
        Assertions.assertTrue(SignLines.same(
                Component.text().append(Component.text("a", null, TextDecoration.BOLD)).append(Component.text("b")).build(),
                Component.text("a", null, TextDecoration.BOLD)
                        .append(Component.text("b").decoration(TextDecoration.BOLD, false))));
    }

    @Test
    void emptyTextIsNoLineHoweverItIsStyled() {
        Assertions.assertTrue(SignLines.same(Component.empty(), Component.text("")));
        Assertions.assertTrue(SignLines.same(Component.empty(), Component.text("", NamedTextColor.RED)));
    }

    @Test
    void linesThatReadOrLookOrActDifferentlyAreNotTheSame() {
        Assertions.assertFalse(SignLines.same(FLAT, Component.text("-=+=-")));
        Assertions.assertFalse(SignLines.same(FLAT, Component.text("other", null, TextDecoration.BOLD)));
        Assertions.assertFalse(SignLines.same(FLAT, FLAT.color(NamedTextColor.RED)));
        Assertions.assertFalse(SignLines.same(FLAT, FLAT.clickEvent(ClickEvent.runCommand("/shop"))));
        Assertions.assertFalse(SignLines.same(Component.text("ab"), Component.text("ba")));
        Assertions.assertFalse(SignLines.same(Component.translatable("block.minecraft.stone"), Component.text("Stone")));
    }

    @Test
    void whatIsNotTextKeepsItsPlaceInTheLine() {
        Component stone = Component.translatable("block.minecraft.stone");

        Assertions.assertTrue(SignLines.same(Component.text("a").append(stone),
                Component.text().append(Component.text("a")).append(stone).build()));
        Assertions.assertFalse(SignLines.same(stone, Component.translatable("block.minecraft.dirt")));
        Assertions.assertFalse(SignLines.same(
                Component.text().append(Component.text("a")).append(stone).append(Component.text("b")).build(),
                Component.text().append(Component.text("ab")).append(stone).build()));
    }

    @Test
    void aClickOnTheParentIsAClickOnEveryChild() {
        ClickEvent click = ClickEvent.runCommand("/shop");

        Assertions.assertTrue(SignLines.same(
                Component.text().clickEvent(click).append(Component.text("a")).append(Component.text("b")).build(),
                Component.text("ab").clickEvent(click)));
    }

    @Test
    void aClickTheGameWouldNotRunIsNotTheSameAsOneItWould() {
        ClickEvent click = ClickEvent.runCommand("/shop");

        // The game runs a click only from the root of a line.
        Assertions.assertFalse(SignLines.same(Component.text("a").clickEvent(click),
                Component.text().append(Component.text("a").clickEvent(click)).build()));
        // A line with no text can still hold a command.
        Assertions.assertFalse(SignLines.same(Component.text("").clickEvent(click), Component.empty()));
    }

    @Test
    void sidesAreTheSameWhenEveryLineIs() {
        Assertions.assertTrue(SignLines.same(List.of(FLAT, Component.text("b")), List.of(NESTED, Component.text("b"))));
        Assertions.assertFalse(SignLines.same(List.of(FLAT, Component.text("b")), List.of(NESTED, Component.text("c"))));
        Assertions.assertFalse(SignLines.same(List.of(FLAT), List.of(FLAT, FLAT)));
    }
}
