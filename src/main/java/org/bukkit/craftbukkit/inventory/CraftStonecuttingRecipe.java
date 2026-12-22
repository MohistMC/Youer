package org.bukkit.craftbukkit.inventory;

import com.mohistmc.youer.bukkit.inventory.ModRecipeMetadata;
import com.mohistmc.youer.bukkit.inventory.ModRecipeSupport;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.util.CraftNamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.StonecuttingRecipe;

public class CraftStonecuttingRecipe extends StonecuttingRecipe implements CraftRecipe {

    private final ModRecipeMetadata modRecipeMetadata;

    public CraftStonecuttingRecipe(NamespacedKey key, ItemStack result, RecipeChoice source) {
        this(key, result, source, null);
    }

    public CraftStonecuttingRecipe(NamespacedKey key, ItemStack result, RecipeChoice source, Recipe<?> nmsRecipe) {
        super(key, result, source);
        this.modRecipeMetadata = nmsRecipe == null ? null : ModRecipeSupport.extract(nmsRecipe);
    }

    @Override
    public ModRecipeMetadata getModRecipeMetadata() {
        return this.modRecipeMetadata;
    }

    public static CraftStonecuttingRecipe fromBukkitRecipe(StonecuttingRecipe recipe) {
        if (recipe instanceof CraftStonecuttingRecipe) {
            return (CraftStonecuttingRecipe) recipe;
        }
        CraftStonecuttingRecipe ret = new CraftStonecuttingRecipe(recipe.getKey(), recipe.getResult(), recipe.getInputChoice());
        ret.setGroup(recipe.getGroup());
        return ret;
    }

    @Override
    public void addToCraftingManager() {
        ItemStack result = this.getResult();

        MinecraftServer.getServer().getRecipeManager().addRecipe(new RecipeHolder<>(CraftNamespacedKey.toMinecraft(this.getKey()), new net.minecraft.world.item.crafting.StonecutterRecipe(this.getGroup(), this.toNMS(this.getInputChoice(), true), CraftItemStack.asNMSCopy(result))));
    }
}
