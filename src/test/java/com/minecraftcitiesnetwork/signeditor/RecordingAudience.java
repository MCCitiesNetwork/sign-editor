package com.minecraftcitiesnetwork.signeditor;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** Records what it was sent. */
public final class RecordingAudience implements Audience {
    public final List<Component> received = new ArrayList<>();

    @Override
    public void sendMessage(@NotNull Component message) {
        this.received.add(message);
    }
}
