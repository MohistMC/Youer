package org.bukkit.craftbukkit.inventory;

import com.mohistmc.youer.api.inventory.ModCustomRequirement;
import com.mohistmc.youer.api.inventory.ModFluidIngredient;
import com.mohistmc.youer.api.inventory.ModdedRecipe;
import com.mohistmc.youer.bukkit.inventory.ModRecipeMetadata;
import com.mohistmc.youer.bukkit.inventory.MohistSpecialIngredient;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.crafting.Ingredient;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.recipe.CookingBookCategory;
import org.bukkit.inventory.recipe.CraftingBookCategory;

public interface CraftRecipe extends Recipe, ModdedRecipe {

    void addToCraftingManager();

    default ModRecipeMetadata getModRecipeMetadata() {
        return null;
    }

    @Override
    default NamespacedKey getRecipeType() {
        ModRecipeMetadata metadata = this.getModRecipeMetadata();
        return metadata == null ? ModRecipeMetadata.UNKNOWN_TYPE : metadata.getRecipeType();
    }

    @Override
    default NamespacedKey getRecipeSerializer() {
        ModRecipeMetadata metadata = this.getModRecipeMetadata();
        return metadata == null ? ModRecipeMetadata.UNKNOWN_SERIALIZER : metadata.getRecipeSerializer();
    }

    @Override
    default List<RecipeChoice> getItemIngredients() {
        ModRecipeMetadata metadata = this.getModRecipeMetadata();
        return metadata == null ? List.of() : metadata.getItemIngredients();
    }

    @Override
    default List<ModFluidIngredient> getFluidIngredients() {
        ModRecipeMetadata metadata = this.getModRecipeMetadata();
        return metadata == null ? List.of() : metadata.getFluidIngredients();
    }

    @Override
    default List<ModCustomRequirement> getCustomRequirements() {
        ModRecipeMetadata metadata = this.getModRecipeMetadata();
        return metadata == null ? List.of() : metadata.getCustomRequirements();
    }

    default Ingredient toNMS(RecipeChoice bukkit, boolean requireNotEmpty) {
        // Paper start
        return toIngredient(bukkit, requireNotEmpty);
    }
    static Ingredient toIngredient(RecipeChoice bukkit, boolean requireNotEmpty) {
        // Paper end
        Ingredient stack;

        if (bukkit == null) {
            stack = Ingredient.EMPTY;
        } else if (bukkit instanceof RecipeChoice.MaterialChoice) {
            stack = new Ingredient(((RecipeChoice.MaterialChoice) bukkit).getChoices().stream().map((mat) -> new net.minecraft.world.item.crafting.Ingredient.ItemValue(CraftItemStack.asNMSCopy(new ItemStack(mat)))));
        } else if (bukkit instanceof RecipeChoice.ExactChoice) {
            stack = new Ingredient(((RecipeChoice.ExactChoice) bukkit).getChoices().stream().map((mat) -> new net.minecraft.world.item.crafting.Ingredient.ItemValue(CraftItemStack.asNMSCopy(mat))));
            stack.exact = true;
            // Paper start - support "empty" choices
        } else if (bukkit == RecipeChoice.empty()) {
            stack = Ingredient.EMPTY;
            // Paper end
        } else {
            throw new IllegalArgumentException("Unknown recipe stack instance " + bukkit);
        }

        stack.getItems();
        if (stack.isVanilla() && requireNotEmpty && stack.getItems().length == 0) {
            throw new IllegalArgumentException("Recipe requires at least one non-air choice!");
        } else {
            return stack;
        }
    }

    public static RecipeChoice toBukkit(Ingredient list) {
        list.getItems();

        if (!list.isVanilla()) {
            return new MohistSpecialIngredient(list);
        }
        net.minecraft.world.item.ItemStack[] items = list.getItems();
        if (items.length == 0) {
            return RecipeChoice.empty(); // Paper - null breaks API contracts
        }

        // Youer - mod items map to Material.AIR in Bukkit, which RecipeChoice rejects
        List<net.minecraft.world.item.ItemStack> valid = new ArrayList<>(items.length);
        for (net.minecraft.world.item.ItemStack item : items) {
            if (item.isEmpty()) continue;
            org.bukkit.Material material = CraftItemType.minecraftToBukkit(item.getItem());
            if (material != null && !material.isAir() && material.isItem()) {
                valid.add(item);
            }
        }
        if (valid.isEmpty()) {
            return RecipeChoice.empty();
        }
        items = valid.toArray(new net.minecraft.world.item.ItemStack[0]);

        if (list.exact) {
            List<org.bukkit.inventory.ItemStack> choices = new ArrayList<>(items.length);
            for (net.minecraft.world.item.ItemStack i : items) {
                choices.add(CraftItemStack.asBukkitCopy(i));
            }

            return new RecipeChoice.ExactChoice(choices);
        } else {

            List<org.bukkit.Material> choices = new ArrayList<>(items.length);
            for (net.minecraft.world.item.ItemStack i : items) {
                choices.add(CraftItemType.minecraftToBukkit(i.getItem()));
            }

            return new RecipeChoice.MaterialChoice(choices);
        }
    }

    public static net.minecraft.world.item.crafting.CraftingBookCategory getCategory(CraftingBookCategory bukkit) {
        return net.minecraft.world.item.crafting.CraftingBookCategory.valueOf(bukkit.name());
    }

    public static CraftingBookCategory getCategory(net.minecraft.world.item.crafting.CraftingBookCategory nms) {
        return CraftingBookCategory.valueOf(nms.name());
    }

    public static net.minecraft.world.item.crafting.CookingBookCategory getCategory(CookingBookCategory bukkit) {
        return net.minecraft.world.item.crafting.CookingBookCategory.valueOf(bukkit.name());
    }

    public static CookingBookCategory getCategory(net.minecraft.world.item.crafting.CookingBookCategory nms) {
        return CookingBookCategory.valueOf(nms.name());
    }
}
