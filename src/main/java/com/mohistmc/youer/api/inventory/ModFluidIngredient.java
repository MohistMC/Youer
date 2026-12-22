package com.mohistmc.youer.api.inventory;

import java.util.List;
import java.util.Objects;
import org.bukkit.NamespacedKey;
import org.jetbrains.annotations.NotNull;

/**
 * A fluid ingredient exposed through the Bukkit recipe API.
 *
 * @param fluids all fluid ids accepted by this ingredient
 * @param amount required amount in mB, or {@code 0} when unknown
 */
public record ModFluidIngredient(@NotNull List<NamespacedKey> fluids, int amount) {

    public ModFluidIngredient {
        Objects.requireNonNull(fluids, "fluids");
        if (fluids.isEmpty()) {
            throw new IllegalArgumentException("fluids cannot be empty");
        }
        if (amount < 0) {
            throw new IllegalArgumentException("amount cannot be negative");
        }
        fluids = List.copyOf(fluids);
    }

    /**
     * Checks whether this ingredient accepts the given fluid id.
     *
     * @param fluid fluid id to test
     * @return true if the fluid is one of the accepted fluids
     */
    public boolean matches(@NotNull NamespacedKey fluid) {
        Objects.requireNonNull(fluid, "fluid");
        return this.fluids.contains(fluid);
    }
}
