package com.mohistmc.youer.bukkit.inventory;

import com.mohistmc.youer.api.inventory.ModCustomRequirement;
import com.mohistmc.youer.api.inventory.ModFluidIngredient;
import java.util.List;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.RecipeChoice;

/**
 * Immutable metadata snapshot used by Bukkit recipe wrappers.
 */
public final class ModRecipeMetadata {

    public static final NamespacedKey UNKNOWN_TYPE = new NamespacedKey("youer", "unknown");
    public static final NamespacedKey UNKNOWN_SERIALIZER = new NamespacedKey("youer", "unknown");

    private final NamespacedKey recipeType;
    private final NamespacedKey recipeSerializer;
    private final List<RecipeChoice> itemIngredients;
    private final List<ModFluidIngredient> fluidIngredients;
    private final List<ModCustomRequirement> customRequirements;

    public ModRecipeMetadata(NamespacedKey recipeType, NamespacedKey recipeSerializer,
                             List<RecipeChoice> itemIngredients,
                             List<ModFluidIngredient> fluidIngredients,
                             List<ModCustomRequirement> customRequirements) {
        this.recipeType = recipeType;
        this.recipeSerializer = recipeSerializer;
        this.itemIngredients = List.copyOf(itemIngredients);
        this.fluidIngredients = List.copyOf(fluidIngredients);
        this.customRequirements = List.copyOf(customRequirements);
    }

    public NamespacedKey getRecipeType() {
        return this.recipeType;
    }

    public NamespacedKey getRecipeSerializer() {
        return this.recipeSerializer;
    }

    public List<RecipeChoice> getItemIngredients() {
        return this.itemIngredients;
    }

    public List<ModFluidIngredient> getFluidIngredients() {
        return this.fluidIngredients;
    }

    public List<ModCustomRequirement> getCustomRequirements() {
        return this.customRequirements;
    }
}
