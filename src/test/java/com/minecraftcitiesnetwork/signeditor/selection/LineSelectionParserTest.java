package com.minecraftcitiesnetwork.signeditor.selection;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
        Assertions.assertInstanceOf(LineSelectionError.NotANumber.class, errorFor(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "5", "0-4", "-1", "1-5", "99999999999999999999"})
    void aNumberOutsideOneToFourIsRejected(String input) {
        Assertions.assertInstanceOf(LineSelectionError.OutOfRange.class, errorFor(input));
    }

    @Test
    void aRangeThatRunsBackwardsIsRejectedWithItsBounds() {
        Assertions.assertEquals(new LineSelectionError.ReversedRange(3, 1), errorFor("3-1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1-3-4", "2-3-"})
    void anItemWithMoreThanOneHyphenIsRejected(String input) {
        Assertions.assertInstanceOf(LineSelectionError.MalformedRange.class, errorFor(input));
    }

    @Test
    void theErrorCarriesTheOffendingText() {
        Assertions.assertEquals(new LineSelectionError.NotANumber("a"), errorFor("1-a"));
        Assertions.assertEquals(new LineSelectionError.OutOfRange("5"), errorFor("2,5"));
        Assertions.assertEquals(new LineSelectionError.MalformedRange("1-3-4"), errorFor("1-3-4"));
        Assertions.assertEquals(new LineSelectionError.NotANumber("1-"), errorFor("1-"));
        Assertions.assertEquals(new LineSelectionError.NotANumber("1,,3"), errorFor("1,,3"));
    }

    @Test
    void aSelectionGivesItsLinesAsListPositions() {
        Assertions.assertEquals(List.of(0, 2), LineSelectionParser.parse("3,1").indices());
    }

    @Test
    void allSelectsEveryLine() {
        Assertions.assertEquals(List.of(1, 2, 3, 4), List.copyOf(LineSelection.ALL.lines()));
        Assertions.assertTrue(LineSelection.ALL.coversEveryLine());
    }

    private static LineSelectionError errorFor(String input) {
        return Assertions.assertThrows(LineSelectionException.class, () -> LineSelectionParser.parse(input)).error();
    }
}
