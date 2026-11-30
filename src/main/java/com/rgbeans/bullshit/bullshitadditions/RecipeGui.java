package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class RecipeGui implements Listener {
    private static final int DETAIL_SIZE = 27;
    private static final int OVERVIEW_SIZE = 54;
    private static final int RECIPES_PER_PAGE = 28;
    private static final int[] GRID_SLOTS = {1, 2, 3, 10, 11, 12, 19, 20, 21};
    private static final int HELPER_SLOT = 49;
    private static final int BACK_SLOT = 4;

    private final JavaPlugin plugin;

    private static final class Menu implements InventoryHolder {
        final Inventory inventory;
        final int page;
        final int recipe;

        Menu(int page, int recipe, Component title) {
            this.page = page;
            this.recipe = recipe;
            inventory = Bukkit.createInventory(this, recipe < 0 ? OVERVIEW_SIZE : DETAIL_SIZE, title);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public RecipeGui(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        openOverview(player, 0);
    }

    private void openOverview(Player player, int page) {
        List<RecipeInfo> recipes = RecipeRegistry.getRecipes();
        Menu menu = new Menu(page, -1, Component.text("Custom Recipes"));
        Inventory inv = menu.inventory;
        fill(inv);

        int start = page * RECIPES_PER_PAGE;
        for (int i = 0; i < RECIPES_PER_PAGE && start + i < recipes.size(); i++) {
            inv.setItem((i / 7 + 1) * 9 + i % 7 + 1, recipes.get(start + i).result().clone());
        }
        if (page > 0) inv.setItem(45, button(Material.ARROW, "Previous page"));
        if (start + RECIPES_PER_PAGE < recipes.size()) inv.setItem(53, button(Material.ARROW, "Next page"));
        ItemStack help = button(Material.PAPER, "Download the Fabric helper");
        help.editMeta(meta -> meta.lore(List.of(Component.text("Litematica wand support and custom item textures.", NamedTextColor.GRAY),
                Component.text("Click for the latest download link in chat.", NamedTextColor.GRAY))));
        inv.setItem(HELPER_SLOT, help);
        player.openInventory(inv);
    }

    private void openDetail(Player player, int page, int recipeIndex) {
        List<RecipeInfo> recipes = RecipeRegistry.getRecipes();
        RecipeInfo recipe = recipes.get(recipeIndex);
        Menu menu = new Menu(page, recipeIndex, Component.text("Recipe: " + recipe.displayName()));
        Inventory inv = menu.inventory;
        fill(inv);
        inv.setItem(BACK_SLOT, button(Material.CRAFTING_TABLE, "All Recipes"));
        for (int i = 0; i < GRID_SLOTS.length && i < recipe.ingredients().length; i++) {
            ItemStack ingredient = recipe.ingredients()[i];
            if (ingredient == null || ingredient.isEmpty()) continue;
            ItemStack icon = ingredient.clone();
            if (recipeOf(ingredient) >= 0) {
                icon.editMeta(meta -> {
                    List<Component> lore = new ArrayList<>();
                    if (meta.lore() != null) lore.addAll(meta.lore());
                    lore.add(Component.text("Click to view recipe", NamedTextColor.YELLOW));
                    meta.lore(lore);
                });
            }
            inv.setItem(GRID_SLOTS[i], icon);
        }
        inv.setItem(14, button(Material.LIME_STAINED_GLASS_PANE, "→"));
        inv.setItem(16, recipe.result().clone());
        if (recipeIndex > 0) inv.setItem(18, button(Material.ARROW, "Previous recipe"));
        if (recipeIndex + 1 < recipes.size()) inv.setItem(26, button(Material.ARROW, "Next recipe"));
        inv.setItem(22, button(Material.KNOWLEDGE_BOOK, (recipeIndex + 1) + " / " + recipes.size()));
        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !event.isLeftClick()) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= menu.inventory.getSize()) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.getOpenInventory().getTopInventory().getHolder() == menu) navigate(player, menu, slot);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    private void navigate(Player player, Menu menu, int slot) {
        int total = RecipeRegistry.size();
        if (menu.recipe < 0) {
            if (slot == HELPER_SLOT) {
                player.closeInventory();
                HelperDownload.sendLink(player);
            } else if (slot == 45 && menu.page > 0) {
                openOverview(player, menu.page - 1);
            } else if (slot == 53 && (menu.page + 1) * RECIPES_PER_PAGE < total) {
                openOverview(player, menu.page + 1);
            } else {
                int row = slot / 9;
                int col = slot % 9;
                if (row < 1 || row > 4 || col < 1 || col > 7) return;
                int index = menu.page * RECIPES_PER_PAGE + (row - 1) * 7 + col - 1;
                if (index < total) openDetail(player, menu.page, index);
            }
            return;
        }

        if (slot == BACK_SLOT) openOverview(player, menu.page);
        else if (slot == 18 && menu.recipe > 0) openDetail(player, menu.page, menu.recipe - 1);
        else if (slot == 26 && menu.recipe + 1 < total) openDetail(player, menu.page, menu.recipe + 1);
        else {
            ItemStack[] ingredients = RecipeRegistry.getRecipes().get(menu.recipe).ingredients();
            for (int i = 0; i < GRID_SLOTS.length && i < ingredients.length; i++) {
                if (GRID_SLOTS[i] != slot) continue;
                int target = recipeOf(ingredients[i]);
                if (target >= 0) openDetail(player, menu.page, target);
                return;
            }
        }
    }

    private static int recipeOf(ItemStack ingredient) {
        if (ingredient == null || !ingredient.hasItemMeta()) return -1;
        List<RecipeInfo> recipes = RecipeRegistry.getRecipes();
        for (int i = 0; i < recipes.size(); i++) {
            if (recipes.get(i).result().isSimilar(ingredient)) return i;
        }
        return -1;
    }

    private static ItemStack button(Material material, String name) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> meta.displayName(Component.text(name, NamedTextColor.YELLOW)));
        return item;
    }

    private static void fill(Inventory inventory) {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        filler.editMeta(meta -> meta.displayName(Component.empty()));
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, filler);
    }
}
