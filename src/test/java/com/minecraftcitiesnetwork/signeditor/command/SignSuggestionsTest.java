package com.minecraftcitiesnetwork.signeditor.command;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParser;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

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
                selection -> selection.equals(LineSelectionParser.parse("1,3")) ? List.of("&cShop", "Open") : List.of());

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

    @Test
    void textThatIsNotASelectionIsNotParsedAndTheSignIsNotRead() {
        SignSuggestions.Suggested suggested = SignSuggestions.arguments("clear 1 He", true, selection -> {
            throw new AssertionError("the sign was read");
        });

        Assertions.assertEquals(SignSuggestions.Suggested.NONE, suggested);
    }
}
