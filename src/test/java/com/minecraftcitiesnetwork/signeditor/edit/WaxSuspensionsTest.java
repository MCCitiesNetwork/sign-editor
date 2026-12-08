package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WaxSuspensionsTest {

    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 2, 64, 2);
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();

    private final FakeSignAccess world = new FakeSignAccess();
    private final WaxSuspensions suspensions = new WaxSuspensions(this.world);

    @Test
    void suspendingTakesTheWaxOffAndReleasingPutsItBack() {
        this.world.place(POSITION, "a").waxed = true;

        this.suspensions.suspend(POSITION, FIRST);
        boolean waxedMeanwhile = this.world.isWaxed(POSITION);
        this.suspensions.release(POSITION, FIRST);

        Assertions.assertFalse(waxedMeanwhile);
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertFalse(this.suspensions.isSuspended(POSITION));
    }

    @Test
    void aSignWithoutWaxIsNeverSuspendedAndNeverWaxed() {
        this.world.place(POSITION, "a");

        this.suspensions.suspend(POSITION, FIRST);
        this.suspensions.release(POSITION, FIRST);

        Assertions.assertFalse(this.suspensions.isSuspended(POSITION));
        Assertions.assertEquals(List.of(), this.world.calls);
    }

    @Test
    void aSignThatPassesToAnotherPlayerStaysOffUntilThatPlayerIsDone() {
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, FIRST);
        this.suspensions.suspend(POSITION, SECOND);

        this.suspensions.release(POSITION, FIRST);
        boolean waxedAfterTheFirst = this.world.isWaxed(POSITION);
        this.suspensions.release(POSITION, SECOND);

        Assertions.assertFalse(waxedAfterTheFirst);
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void releasingForAPlayerWhoHoldsNothingDoesNothing() {
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, FIRST);

        this.suspensions.release(POSITION, SECOND);

        Assertions.assertTrue(this.suspensions.isSuspended(POSITION));
        Assertions.assertFalse(this.world.isWaxed(POSITION));
    }

    @Test
    void aSuspendedSignIsSuspendedForEveryoneButItsHolder() {
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, FIRST);

        Assertions.assertFalse(this.suspensions.isSuspendedForOthers(POSITION, FIRST));
        Assertions.assertTrue(this.suspensions.isSuspendedForOthers(POSITION, SECOND));
    }

    @Test
    void aForgottenSuspensionNeverPutsTheWaxBack() {
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, FIRST);

        this.suspensions.forget(POSITION);
        this.suspensions.release(POSITION, FIRST);

        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertFalse(this.suspensions.isSuspended(POSITION));
    }
}
