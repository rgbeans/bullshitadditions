package com.rgbeans.bullshit.bullshitadditions;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.Crafter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;

import java.util.HashMap;
import java.util.Map;

final class FuelCrafting implements Listener {
    private static final int FUEL_SLOTS = 4;
    private static final Map<NamespacedKey, Upgrade> RECIPES = new HashMap<>();

    private record Upgrade(RecipeChoice fuel, ItemStack stone, ItemStack result) {}

    static void register(NamespacedKey key, String name, ItemStack result, ItemStack fuel) {
        ItemStack stone = ExpansionItems.philosopherStone();
        RecipeChoice choice = fuel.hasItemMeta() ? new RecipeChoice.ExactChoice(fuel)
                : new RecipeChoice.MaterialChoice(fuel.getType());
        ShapelessRecipe recipe = new ShapelessRecipe(key, result);
        recipe.addIngredient(new RecipeChoice.ExactChoice(stone));
        ItemStack[] ingredients = new ItemStack[9];
        ingredients[0] = stone;
        for (int i = 1; i <= FUEL_SLOTS; i++) {
            recipe.addIngredient(choice);
            ingredients[i] = fuel.clone();
        }
        Bukkit.addRecipe(recipe);
        RECIPES.put(key, new Upgrade(choice, stone, result));
        RecipeRegistry.register(new RecipeInfo(name, result, ingredients));
    }

    static boolean isCatalyst(ItemStack ingredient, ItemStack result) {
        return ExpansionItems.isPhilosopherStone(ingredient)
                && RECIPES.values().stream().anyMatch(upgrade -> upgrade.result().isSimilar(result));
    }

    private static Upgrade upgrade(Recipe recipe) {
        return recipe instanceof Keyed keyed ? RECIPES.get(keyed.getKey()) : null;
    }

    private static int craftsAvailable(ItemStack[] matrix, Upgrade upgrade) {
        int stoneCount = 0;
        int fuelCount = 0;
        int quantity = Integer.MAX_VALUE;
        for (ItemStack item : matrix) {
            if (item == null || item.isEmpty()) continue;
            if (upgrade.stone().isSimilar(item)) {
                if (item.getAmount() != 1) return 0;
                stoneCount++;
            } else if (upgrade.fuel().test(item)
                    && (!(upgrade.fuel() instanceof RecipeChoice.MaterialChoice)
                    || item.getPersistentDataContainer().isEmpty())) {
                fuelCount++;
                quantity = Math.min(quantity, item.getAmount());
            } else {
                return 0;
            }
        }
        return stoneCount == 1 && fuelCount == FUEL_SLOTS ? quantity : 0;
    }

    private static void consumeFuel(ItemStack[] matrix, Upgrade upgrade, int crafts) {
        for (int i = 0; i < matrix.length; i++) {
            ItemStack item = matrix[i];
            if (item == null || item.isEmpty() || upgrade.stone().isSimilar(item)) continue;
            int remaining = item.getAmount() - crafts;
            matrix[i] = remaining > 0 ? item.asQuantity(remaining) : null;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        Upgrade upgrade = upgrade(event.getRecipe());
        if (upgrade == null || !(event.getWhoClicked() instanceof Player player)) return;
        event.setCancelled(true);

        ItemStack[] matrix = event.getInventory().getMatrix();
        int available = craftsAvailable(matrix, upgrade);
        ItemStack result = event.getCurrentItem();
        if (available <= 0 || result == null || !result.isSimilar(upgrade.result())) return;

        int crafted = deliver(player, event, result, available);
        if (crafted > 0) {
            consumeFuel(matrix, upgrade, crafted);
            event.getInventory().setMatrix(matrix);
        }
    }

    private static int deliver(Player player, CraftItemEvent event, ItemStack result, int available) {
        var inventory = player.getInventory();
        if (event.isShiftClick()) {
            int requested = Math.min(available, result.getMaxStackSize());
            var overflow = inventory.addItem(result.asQuantity(requested));
            return requested - overflow.values().stream().mapToInt(ItemStack::getAmount).sum();
        }

        ClickType click = event.getClick();
        if (click == ClickType.LEFT || click == ClickType.RIGHT) {
            ItemStack stack = mergeOne(event.getCursor(), result);
            if (stack == null) return 0;
            player.setItemOnCursor(stack);
            return 1;
        }
        if (click == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            int slot = event.getHotbarButton();
            ItemStack stack = mergeOne(inventory.getItem(slot), result);
            if (stack == null) return 0;
            inventory.setItem(slot, stack);
            return 1;
        }
        if (click == ClickType.SWAP_OFFHAND) {
            ItemStack stack = mergeOne(inventory.getItemInOffHand(), result);
            if (stack == null) return 0;
            inventory.setItemInOffHand(stack);
            return 1;
        }
        return 0;
    }

    private static ItemStack mergeOne(ItemStack current, ItemStack result) {
        if (current == null || current.isEmpty()) return result.asOne();
        return current.isSimilar(result) && current.getAmount() < current.getMaxStackSize()
                ? current.asQuantity(current.getAmount() + 1) : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        Upgrade upgrade = upgrade(event.getRecipe());
        if (upgrade == null) return;

        // Paper's crafting recipes cannot declare a catalyst remainder.
        event.setCancelled(true);
        Block block = event.getBlock();
        if (!(block.getState(false) instanceof Crafter crafter)
                || !(block.getBlockData() instanceof org.bukkit.block.data.type.Crafter blockData)) return;
        Inventory inventory = crafter.getInventory();
        ItemStack[] matrix = inventory.getStorageContents();
        if (craftsAvailable(matrix, upgrade) == 0 || !event.getResult().isSimilar(upgrade.result())) return;

        BlockFace facing = BlockFace.valueOf(blockData.getOrientation().name().split("_", 2)[0]);
        if (dispense(inventory, block.getRelative(facing), facing, upgrade.result().asOne())) {
            consumeFuel(matrix, upgrade, 1);
            inventory.setStorageContents(matrix);
        }
    }

    private static boolean dispense(Inventory source, Block front, BlockFace facing, ItemStack item) {
        if (front.getState(false) instanceof Container container) {
            Inventory destination = container.getInventory();
            switch (destination.getType()) {
                case CHEST, BARREL, SHULKER_BOX, HOPPER, DISPENSER, DROPPER -> {
                    var move = new InventoryMoveItemEvent(source, item, destination, true);
                    if (!move.callEvent() || !move.getItem().equals(item)) return false;
                    if (destination.addItem(item.clone()).isEmpty()) return true;
                }
                default -> { }
            }
        }
        var drop = front.getWorld().dropItem(front.getLocation().add(0.5, 0.5, 0.5), item,
                entity -> entity.setVelocity(facing.getDirection().multiply(0.2)));
        return drop.isValid();
    }
}
