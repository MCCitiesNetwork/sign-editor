package com.minecraftcitiesnetwork.signeditor.command;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionError;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionException;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LinesAndTextTest {

    private static List<Integer> lines(LinesAndText parsed) {
        return List.copyOf(parsed.selection().lines());
    }

    @Test
    void theFirstWordIsTheSelectionAndTheRestIsTheText() {
        LinesAndText parsed = LinesAndText.parse("3,1 a b c");

        Assertions.assertEquals(List.of(1, 3), lines(parsed));
        Assertions.assertEquals("a b c", parsed.text());
    }

    @Test
    void aSelectionAloneHasNoText() {
        LinesAndText parsed = LinesAndText.parse("2-4");

        Assertions.assertEquals(List.of(2, 3, 4), lines(parsed));
        Assertions.assertNull(parsed.text());
    }

    @Test
    void thePlayersSpacingIsKept() {
        Assertions.assertEquals(" two  spaces ", LinesAndText.parse("1  two  spaces ").text());
        Assertions.assertEquals("", LinesAndText.parse("1 ").text());
    }

    @Test
    void anInvalidSelectionIsRejectedWhateverFollowsIt() {
        LineSelectionException rejected = Assertions.assertThrows(LineSelectionException.class,
                () -> LinesAndText.parse("9 hello"));

        Assertions.assertEquals(new LineSelectionError.OutOfRange("9"), rejected.error());
    }

    @ParameterizedTest
    @CsvSource({"1,true", "4 hello,true", "9 hello,true", "foo,false", "-1,false", "',1',false", "'',false"})
    void theShorthandAppliesOnlyWhenTheFirstCharacterIsADigit(String argument, boolean expected) {
        Assertions.assertEquals(expected, LinesAndText.startsLikeSelection(argument));
    }
}
