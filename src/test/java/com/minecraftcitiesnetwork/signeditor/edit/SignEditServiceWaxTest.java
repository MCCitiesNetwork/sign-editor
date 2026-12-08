package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.TestWiring;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignEditServiceWaxTest {

    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 5, 64, 5);

    private final TestWiring wiring = new TestWiring();
    private final FakeSignAccess world = this.wiring.world;
    private final WaxSuspensions suspensions = this.wiring.suspensions;
    private final SignEditService service = this.wiring.service;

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
    void waxChangesLeaveTheTextAloneAndRaiseNoEvent() {
        this.world.place(POSITION, "a");

        this.service.setWax(POSITION, true);

        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.readLines(new SignSide(POSITION, SignFace.FRONT)));
        Assertions.assertFalse(this.world.calls.contains("event"));
    }

    @Test
    void waxingASignWhoseWaxIsOnlyOffForAnEditorSessionChangesNothing() {
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, UUID.randomUUID());

        Assertions.assertInstanceOf(WaxResult.Unchanged.class, this.service.setWax(POSITION, true));
    }

    @Test
    void unwaxingASignWhoseWaxIsOffForAnEditorSessionKeepsTheWaxFromComingBack() {
        UUID editor = UUID.randomUUID();
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, editor);

        WaxResult result = this.service.setWax(POSITION, false);
        this.suspensions.release(POSITION, editor);

        Assertions.assertInstanceOf(WaxResult.Removed.class, result);
        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertTrue(this.world.calls.contains("feedback-off"));
    }

    @Test
    void unwaxingRemovesWaxThatCameBackWhileTheSignWasOpenInAnEditor() {
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, UUID.randomUUID());
        // Something else waxed the sign again meanwhile.
        this.world.signs.get(POSITION).waxed = true;

        Assertions.assertInstanceOf(WaxResult.Removed.class, this.service.setWax(POSITION, false));

        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertFalse(this.suspensions.isSuspended(POSITION));
    }
}
