package com.rgbeans.bullshit.bullshitadditions;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class BlackMatter {

    static final NamespacedKey KEY = new NamespacedKey("bullshitadditions", "gray_matter");

    private BlackMatter() {}

    public static ItemStack create() {
        ItemStack item = new ItemStack(Material.CLAY_BALL);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.DARK_GRAY + "Black Matter");
        meta.setLore(List.of(
                ChatColor.GRAY + "Dense with potential",
                ChatColor.DARK_GRAY + "Highly concentrated EMC"
        ));
        AlchemyItems.skin(meta, "gray_matter");
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(KEY, PersistentDataType.BOOLEAN, true);
        item.setItemMeta(meta);
        return item;
    }

    static org.bukkit.inventory.RecipeChoice.ExactChoice recipeChoice() {
        ItemStack current = create();
        ItemStack legacy = current.clone();
        legacy.editMeta(meta -> meta.setDisplayName(ChatColor.DARK_GRAY + "Gray Matter"));
        ItemStack oldest = legacy.clone();
        oldest.editMeta(meta -> meta.setCustomModelDataComponent(null));
        return new org.bukkit.inventory.RecipeChoice.ExactChoice(current, legacy, oldest);
    }

    static boolean rename(ItemStack item) {
        if (!isItem(item)) return false;
        ItemMeta meta = item.getItemMeta();
        if (!(ChatColor.DARK_GRAY + "Gray Matter").equals(meta.getDisplayName())) return false;
        meta.setDisplayName(ChatColor.DARK_GRAY + "Black Matter");
        AlchemyItems.skin(meta, "gray_matter");
        item.setItemMeta(meta);
        return true;
    }

    public static boolean isItem(ItemStack item) {
        if (item == null || item.getType() != Material.CLAY_BALL || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(KEY, PersistentDataType.BOOLEAN);
    }
}
