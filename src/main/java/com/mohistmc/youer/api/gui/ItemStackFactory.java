package com.mohistmc.youer.api.gui;

import com.mohistmc.youer.api.ItemAPI;
import com.mohistmc.youer.feature.GlobalVariableSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemRarity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/**
 * Fluent builder for {@code ItemStack} display items.
 * Calling {@code player(Player)} resolves lore via {@code GlobalVariableSystem}.
 *
 * @author LSeng
 */
public class ItemStackFactory {

    ItemStack item;
    Player player;

    /**
     * Creates one item from a material name or key.
     *
     * @param typeOrKey material name or {@code namespace:key}
     */
    public ItemStackFactory(String typeOrKey) {
        this(Material.matchMaterial(typeOrKey), 1);
    }

    /**
     * Creates one item of a material.
     *
     * @param type material
     */
    public ItemStackFactory(Material type) {
        this(type, 1);
    }

    /**
     * Creates an item stack from a material name or key.
     *
     * @param typeOrKey material name or {@code namespace:key}
     * @param amount stack size
     */
    public ItemStackFactory(String typeOrKey, int amount) {
        this(Material.matchMaterial(typeOrKey), amount);
    }

    /**
     * Creates an item stack of a material.
     *
     * @param type material
     * @param amount stack size
     */
    public ItemStackFactory(Material type, int amount) {
        this.item = new ItemStack(type, amount);
    }

    /**
     * Creates a builder from a cloned {@code ItemStack}.
     *
     * @param item source item
     */
    public ItemStackFactory(ItemStack item) {
        this.item = item.clone();
    }

    /**
     * Returns the built {@code ItemStack}.
     *
     * @return built item
     */
    public ItemStack build() {
        return this.item;
    }

    /**
     * Sets the display name.
     */
    public ItemStackFactory setDisplayName(String name) {
        ItemMeta im = this.item.getItemMeta();
        if (im == null) {
            return this;
        }
        im.setDisplayName(name);
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Adds an enchantment at level 1.
     */
    public ItemStackFactory setEnchantment(Enchantment enchantment) {
        return setEnchantment(enchantment, 1);
    }

    /**
     * Adds an enchantment; enchanted books use stored enchantments.
     */
    public ItemStackFactory setEnchantment(Enchantment enchantment, int level) {
        ItemMeta im = this.item.getItemMeta();
        if (im == null || enchantment == null) {
            return this;
        }
        // Enchanted books render the stored-enchant component, not the regular one
        if (im instanceof EnchantmentStorageMeta storage) {
            storage.addStoredEnchant(enchantment, level, false);
        } else {
            im.addEnchant(enchantment, level, false);
        }
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Replaces lore, resolving variables when a player is set.
     */
    public ItemStackFactory setLore(List<String> lores) {
        ItemMeta im = this.item.getItemMeta();
        if (im == null) {
            return this;
        }
        List<String> lores_ = lores.stream().map(this::hook).collect(Collectors.toList());
        im.setLore(lores_);
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Appends one lore line, resolving variables when a player is set.
     */
    public ItemStackFactory addLore(String lore) {
        ItemMeta im = this.item.getItemMeta();
        if (im == null) {
            return this;
        }
        List<String> lores = im.getLore();
        if (lores == null) {
            lores = new ArrayList<>();
        }
        lores.add(hook(lore));
        im.setLore(lores);
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Sets custom model data.
     */
    public ItemStackFactory customModelData(int customModelData) {
        ItemMeta im = this.item.getItemMeta();
        if (im == null) {
            return this;
        }
        im.setCustomModelData(customModelData);
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Hides the item tooltip.
     */
    public ItemStackFactory hideTooltip() {
        ItemMeta im = this.item.getItemMeta();
        if (im == null) {
            return this;
        }
        im.setHideTooltip(true);
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Binds a player for lore variable resolution and skull ownership.
     */
    public ItemStackFactory player(Player player) {
        this.player = player;
        return this;
    }

    /**
     * Sets the stack size.
     */
    public ItemStackFactory setAmount(int amount) {
        item.setAmount(amount);
        return this;
    }

    /**
     * Sets item durability.
     */
    public ItemStackFactory setDurability(short durability) {
        item.setDurability(durability);
        return this;
    }

    /**
     * Hides vanilla item meta lines.
     */
    public ItemStackFactory addItemFlags(ItemFlag... itemFlags) {
        ItemMeta im = this.item.getItemMeta();
        if (im == null) {
            return this;
        }
        im.addItemFlags(itemFlags);
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Sets item rarity.
     */
    public ItemStackFactory addItemRarity(ItemRarity rarity) {
        ItemMeta im = this.item.getItemMeta();
        if (im == null) {
            return this;
        }
        im.setRarity(rarity);
        this.item.setItemMeta(im);
        return this;
    }

    /**
     * Applies a base64 skull texture; no-op unless {@code player(Player)} was called.
     */
    public ItemStackFactory head(String base64) {
        if (player == null || !(this.item.getItemMeta() instanceof SkullMeta meta)) {
            return this;
        }
        meta.displayName(player.name());
        ItemAPI.setSkullTexture(meta, base64);
        this.item.setItemMeta(meta);
        return this;
    }

    /**
     * Returns a player head owned by the bound player, or a plain head.
     */
    public ItemStack buildHead() {
        if (isSkull() && player != null) {
            SkullMeta meta = (SkullMeta) this.item.getItemMeta();
            meta.displayName(player.name());
            meta.setOwningPlayer(player);
            this.item.setItemMeta(meta);
        } else {
            this.item = item.withType(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) this.item.getItemMeta();
            this.item.setItemMeta(meta);
        }

        return item;
    }

    /**
     * Returns whether the item is a {@code PLAYER_HEAD}.
     */
    public boolean isSkull() {
        return item.getType() == Material.PLAYER_HEAD;
    }

    private String hook(String text) {
        if (player != null) {
            return GlobalVariableSystem.as(player, text);
        }
        return text;
    }

}
