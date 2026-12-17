package com.quest.config;

import org.bukkit.configuration.file.YamlConfiguration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class YamlDefaultsTest {

    @Test
    void mergesMissingKeysIncludingNestedSections() throws Exception {
        YamlConfiguration user = new YamlConfiguration();
        user.loadFromString("menus:\n  main:\n    title: Mine\n");
        YamlConfiguration defaults = new YamlConfiguration();
        defaults.loadFromString("""
                menus:
                  main:
                    title: Default
                    size: 54
                  new-menu:
                    title: New
                    buttons:
                      close:
                        slot: 0
                """);

        YamlDefaults.mergeMissing(user, defaults);

        assertEquals("Mine", user.getString("menus.main.title"), "user values win");
        assertEquals(54, user.getInt("menus.main.size"), "missing scalar is merged");
        assertEquals("New", user.getString("menus.new-menu.title"), "missing section is created");
        assertEquals(0, user.getInt("menus.new-menu.buttons.close.slot"), "nested defaults are merged");
    }
}
