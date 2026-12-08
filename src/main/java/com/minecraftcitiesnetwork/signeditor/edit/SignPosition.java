package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Where a sign is. A plain value, so the rule classes need no server type.
 *
 * @param world the world's unique id
 * @param x block x
 * @param y block y
 * @param z block z
 */
public record SignPosition(@NotNull UUID world, int x, int y, int z) {
}
