package com.mohistmc.youer.api.inventory;

import java.util.Objects;
import org.bukkit.NamespacedKey;
import org.jetbrains.annotations.NotNull;

/**
 * A mod-specific recipe requirement that is not a regular item or fluid
 * ingredient.
 *
 * @param type requirement type key, for example {@code overgeared:material}
 * @param key requirement key as defined by the mod
 * @param amount required amount
 */
public record ModCustomRequirement(@NotNull NamespacedKey type, @NotNull String key, int amount) {

    public ModCustomRequirement {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(key, "key");
        if (amount < 0) {
            throw new IllegalArgumentException("amount cannot be negative");
        }
    }
}
