package com.minecraftcitiesnetwork.signeditor.listener;

import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.waiting.PendingAction;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlayerQuitListenerTest {

    @Test
    void aPlayerWhoQuitsIsForgotten() {
        TestWiring wiring = new TestWiring();
        wiring.actions.request(wiring.player, new PendingAction.Wax());

        new PlayerQuitListener(wiring.actions).forget(wiring.player);

        Assertions.assertNull(wiring.slots.current(wiring.player));
    }
}
