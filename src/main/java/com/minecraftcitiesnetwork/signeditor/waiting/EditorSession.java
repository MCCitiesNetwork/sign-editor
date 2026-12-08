package com.minecraftcitiesnetwork.signeditor.waiting;

import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The time between the sign editor opening for a player and the plugin reporting what they submitted. */
public sealed interface EditorSession extends Waiting {

    /** The side of the sign being edited. */
    @NotNull SignSide side();

    /**
     * The editor is open and the player has not submitted yet.
     *
     * @param side the side of the sign being edited
     * @param shown the four lines as the player was shown them, in the form a player types
     */
    record Open(@NotNull SignSide side, @NotNull List<String> shown) implements EditorSession {

        public Open {
            shown = List.copyOf(shown);
        }
    }

    /**
     * The player submitted, and the other plugins are being asked.
     *
     * @param side the side of the sign being edited
     * @param before the side's four lines when the player submitted
     * @param staged the lines the plugin wrote into the sign change event
     */
    record Submitted(@NotNull SignSide side, @NotNull List<Component> before,
                     @NotNull List<Component> staged) implements EditorSession {

        public Submitted {
            before = List.copyOf(before);
            staged = List.copyOf(staged);
        }
    }
}
