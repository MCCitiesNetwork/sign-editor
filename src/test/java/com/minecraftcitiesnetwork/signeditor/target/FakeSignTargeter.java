package com.minecraftcitiesnetwork.signeditor.target;

import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class FakeSignTargeter implements SignTargeter {
    public @Nullable SignSide inView;
    public @NotNull SignFace facing = SignFace.FRONT;
    /** False stands in for a click on a block that is not a sign. */
    public boolean signThere = true;

    @Override
    public @NotNull Optional<SignSide> inView(@NotNull UUID player) {
        return Optional.ofNullable(this.inView);
    }

    @Override
    public @NotNull Optional<SignSide> facing(@NotNull UUID player, @NotNull SignPosition position) {
        return this.signThere ? Optional.of(new SignSide(position, this.facing)) : Optional.empty();
    }
}
