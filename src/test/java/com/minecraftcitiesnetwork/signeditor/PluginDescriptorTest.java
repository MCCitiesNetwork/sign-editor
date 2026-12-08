package com.minecraftcitiesnetwork.signeditor;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;

class PluginDescriptorTest {

    private static final ConfigurationNode DESCRIPTOR = TestFiles.bundledNode("paper-plugin.yml");

    @Test
    void everyPermissionConstantIsDeclaredWithADescriptionAndDefaultsToOp() {
        for (String node : TestFiles.stringConstants(Permissions.class)) {
            ConfigurationNode declared = DESCRIPTOR.node("permissions", node);
            Assertions.assertFalse(declared.virtual(), node + " is not declared in paper-plugin.yml");
            Assertions.assertFalse(declared.node("description").getString("").isBlank(), node + " has no description");
            Assertions.assertEquals("op", declared.node("default").getString(), node + " must default to op");
        }
    }

    @Test
    void everyDeclaredPermissionHasAConstant() {
        Set<String> constants = new HashSet<>(TestFiles.stringConstants(Permissions.class));
        for (Object node : DESCRIPTOR.node("permissions").childrenMap().keySet()) {
            Assertions.assertTrue(constants.contains(String.valueOf(node)), node + " has no constant in Permissions");
        }
    }

    @Test
    void theWildcardGrantsEveryOtherNode() {
        Set<String> children = new HashSet<>();
        for (Object child : DESCRIPTOR.node("permissions", Permissions.ALL, "children").childrenMap().keySet()) {
            children.add(String.valueOf(child));
        }
        Set<String> others = new HashSet<>(TestFiles.stringConstants(Permissions.class));
        others.remove(Permissions.ALL);
        Assertions.assertEquals(others, children);
    }

    @Test
    void theDescriptorTargetsPaper263AndDeclaresNoCommandsOrFoliaSupport() {
        Assertions.assertEquals("26.3", DESCRIPTOR.node("api-version").getString());
        Assertions.assertEquals("SignEditor", DESCRIPTOR.node("name").getString());
        Assertions.assertTrue(DESCRIPTOR.node("commands").virtual());
        Assertions.assertTrue(DESCRIPTOR.node("folia-supported").virtual());
    }
}
