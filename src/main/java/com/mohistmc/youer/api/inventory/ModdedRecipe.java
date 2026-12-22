package com.mohistmc.youer.api.inventory;

import java.util.List;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.jetbrains.annotations.NotNull;

/**
 * A read-only Bukkit view of recipe metadata that is normally only available
 * through the vanilla/NeoForge recipe objects.
 */
public interface ModdedRecipe extends Recipe, Keyed {

    /**
     * Gets the recipe type key, for example {@code create:mixing} or
     * {@code farmersdelight:cooking}.
     *
     * @return the recipe type key
     */
    @NotNull
    NamespacedKey getRecipeType();

    /**
     * Gets the recipe serializer key. This is useful for modded recipes that
     * reuse a vanilla recipe type while using their own serializer.
     *
     * @return the recipe serializer key
     */
    @NotNull
    NamespacedKey getRecipeSerializer();

    /**
     * Gets all item ingredient slots in recipe order.
     * Empty slots are represented by {@link RecipeChoice#empty()}.
     *
     * @return an immutable list of item ingredient choices
     */
    @NotNull
    List<RecipeChoice> getItemIngredients();

    /**
     * Gets all fluid ingredient inputs. Each entry contains every fluid id
     * accepted by that ingredient and the required amount in mB.
     * An amount of {@code 0} means the recipe did not expose a fixed amount.
     *
     * @return an immutable list of fluid ingredients
     */
    @NotNull
    List<ModFluidIngredient> getFluidIngredients();

    /**
     * Gets additional mod-specific requirements that cannot be represented as
     * vanilla item or fluid ingredients.
     *
     * @return an immutable list of custom requirements
     */
    @NotNull
    List<ModCustomRequirement> getCustomRequirements();
}
