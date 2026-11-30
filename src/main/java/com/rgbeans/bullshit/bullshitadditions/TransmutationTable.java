package com.rgbeans.bullshit.bullshitadditions;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Supplier;

public final class TransmutationTable implements Listener {

    public record TransmutableItem(
            String key,
            Material material,
            Supplier<ItemStack> creator,
            NamespacedKey pdcKey,
            long emc
    ) {
    }

    private record Identity(NamespacedKey key, Material material) {}

    private static final Map<String, TransmutableItem> TRANSMUTABLE = new LinkedHashMap<>();
    private static final Map<Identity, TransmutableItem> ITEM_VALUES = new HashMap<>();

    private static Identity identity(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        var data = item.getPersistentDataContainer();
        for (NamespacedKey key : data.getKeys()) {
            if (key.getNamespace().equals("bullshitadditions") && !key.equals(MatterArmor.LEGACY_PERKS)
                    && data.has(key, PersistentDataType.BOOLEAN)) {
                return new Identity(key, ExpansionItems.canonicalMaterial(key, item.getType()));
            }
        }
        return null;
    }

    static void registerRecipes(java.util.logging.Logger logger) {
        TRANSMUTABLE.clear();
        ITEM_VALUES.clear();
        List<RecipeInfo> remaining = new ArrayList<>(RecipeRegistry.getRecipes());
        boolean progress;
        do {
            progress = false;
            for (var iterator = remaining.iterator(); iterator.hasNext();) {
                RecipeInfo recipe = iterator.next();
                Identity id = identity(recipe.result());
                if (id == null || ITEM_VALUES.containsKey(id)) {
                    iterator.remove();
                    continue;
                }
                long cost;
                try {
                    cost = recipeCost(recipe);
                } catch (ArithmeticException ignored) {
                    iterator.remove();
                    logger.warning("EMC price exceeds the supported item price for " + recipe.displayName());
                    continue;
                }
                if (cost <= 0) continue;
                String key = id.key().getKey();
                if (id.key().equals(EnergyCondenser.ITEM_KEY)) key = "energy_condenser";
                if (id.key().equals(TargetDummyItem.KEY)) key = "target_dummy";
                if (id.key().equals(BlockMachines.MACHINE)) {
                    key = id.material() == Material.DISPENSER ? "block_breaker" : "block_placer";
                }
                var item = new TransmutableItem(key, id.material(), () -> recipe.result().asOne(), id.key(),
                        Math.max(1, cost / recipe.result().getAmount()));
                TRANSMUTABLE.put(key, item);
                ITEM_VALUES.put(id, item);
                iterator.remove();
                progress = true;
            }
        } while (progress);
        for (RecipeInfo recipe : remaining) logger.warning("No EMC price for " + recipe.displayName());
    }

    private static long recipeCost(RecipeInfo recipe) {
        long cost = 0;
        for (ItemStack ingredient : recipe.ingredients()) {
            if (ingredient == null || ingredient.isEmpty() || FuelCrafting.isCatalyst(ingredient, recipe.result())) continue;
            Identity id = identity(ingredient);
            long value;
            if (id != null) {
                TransmutableItem registered = ITEM_VALUES.get(id);
                if (registered == null) return 0;
                value = registered.emc();
            } else {
                Long base = EMCEngine.get(ingredient.getType());
                value = base == null ? 1 : Math.max(1, base);
            }
            cost = Math.addExact(cost, Math.multiplyExact(value, ingredient.getAmount()));
        }
        return cost;
    }

    public static TransmutableItem getTransmutable(String key) {
        return TRANSMUTABLE.get(key.equals("black_matter") ? "gray_matter" : key);
    }

    static TransmutableItem matchTransmutable(ItemStack item) {
        return ITEM_VALUES.get(identity(item));
    }

    static BigInteger burnValue(ItemStack item) {
        if (item == null || item.isEmpty()) return BigInteger.ZERO;
        long value = AlchemyItems.value(item);
        if (value <= 0) return BigInteger.ZERO;
        return BigInteger.valueOf(value).add(BigInteger.valueOf(AlchemyItems.storedEmc(item)))
                .multiply(BigInteger.valueOf(item.getAmount()));
    }

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;
    private static final int ITEMS_PER_PAGE = (ROWS - 1) * 9;
    private static final int PREV_SLOT = 45;
    private static final int NEXT_SLOT = 53;
    private static final int FURNACE_SLOT = 49;
    private static final int EMC_SLOT = 47;
    private static final int STAR_SLOT = 51;

    private static final ItemStack BACKGROUND;
    private static final ItemStack FURNACE_ICON;

    static {
        BACKGROUND = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta bgMeta = BACKGROUND.getItemMeta();
        bgMeta.setDisplayName(" ");
        BACKGROUND.setItemMeta(bgMeta);

        FURNACE_ICON = new ItemStack(Material.FURNACE);
        ItemMeta furnaceMeta = FURNACE_ICON.getItemMeta();
        furnaceMeta.setDisplayName(ChatColor.GOLD + "Burn items for EMC");
        furnaceMeta.setLore(List.of(ChatColor.GRAY + "Drag items here to learn and burn them"));
        FURNACE_ICON.setItemMeta(furnaceMeta);
    }

    private final JavaPlugin plugin;
    private final PlayerDataManager dataManager;
    private final Map<UUID, Integer> playerPages = new HashMap<>();

    TransmutationTable(JavaPlugin plugin, PlayerDataManager dataManager) {
        this.plugin = plugin;
        this.dataManager = dataManager;
    }

    public void open(Player player) {
        open(player, 0);
    }

    private record DisplayEntry(ItemStack stack, long emc, String customKey) {}

    private void open(Player player, int page) {
        PlayerData data = dataManager.get(player.getUniqueId());

        List<DisplayEntry> entries = new ArrayList<>();

        for (Material mat : data.learned()) {
            if (mat != null && mat.isItem() && mat != Material.AIR && EMCEngine.has(mat)) {
                entries.add(new DisplayEntry(new ItemStack(mat), EMCEngine.get(mat), null));
            }
        }

        for (TransmutableItem ti : TRANSMUTABLE.values()) {
            if (data.learnedCustom().contains(ti.key())) {
                entries.add(new DisplayEntry(ti.creator().get(), ti.emc(), ti.key()));
            }
        }

        entries.sort(Comparator.comparingLong(DisplayEntry::emc));

        int totalPages = Math.max(1, (entries.size() + ITEMS_PER_PAGE - 1) / ITEMS_PER_PAGE);
        if (page < 0) page = 0;
        if (page >= totalPages) page = totalPages - 1;
        playerPages.put(player.getUniqueId(), page);

        Inventory inv = Bukkit.createInventory(null, SIZE, "Transmutation Table");

        if (!SchematicWand.hasHelper(player)) {
            for (int i = 0; i < SIZE; i++) inv.setItem(i, BACKGROUND.clone());
        }

        int start = page * ITEMS_PER_PAGE;
        for (int i = 0; i < ITEMS_PER_PAGE && (start + i) < entries.size(); i++) {
            DisplayEntry entry = entries.get(start + i);
            ItemStack display = entry.stack().clone();
            ItemMeta meta = display.getItemMeta();
            if (meta == null) continue;
            meta.setLore(List.of(
                    ChatColor.GRAY + "EMC: " + EMCEngine.formatEmc(entry.emc()),
                    ChatColor.DARK_GRAY + "Left-click: buy 1",
                    ChatColor.DARK_GRAY + "Shift-click: buy stack"
            ));
            display.setItemMeta(meta);
            inv.setItem(i, display);
        }

        inv.setItem(FURNACE_SLOT, FURNACE_ICON.clone());

        if (page > 0) {
            inv.setItem(PREV_SLOT, createArrow("§e← Previous", "§7Page " + page + "/" + totalPages));
        }
        if (page < totalPages - 1) {
            inv.setItem(NEXT_SLOT, createArrow("§eNext →", "§7Page " + (page + 2) + "/" + totalPages));
        }

        ItemStack charger = new ItemStack(Material.AMETHYST_SHARD);
        charger.editMeta(meta -> {
            meta.setDisplayName("§dKlein Star Charger");
            meta.setLore(List.of("§7Hold an EMC star on your cursor",
                    "§7Left-click: Charge from your EMC", "§7Right-click: Return stored EMC"));
            AlchemyItems.skin(meta, "star_charger");
        });
        inv.setItem(STAR_SLOT, charger);
        updateBalance(inv, data);
        player.openInventory(inv);
    }

    private void updateBalance(Inventory inv, PlayerData data) {
        ItemStack emcDisplay = new ItemStack(Material.SUNFLOWER);
        emcDisplay.editMeta(meta -> meta.setDisplayName(ChatColor.GOLD + "Your EMC: " + ChatColor.WHITE
                + EMCEngine.formatEmc(data.emc())));
        inv.setItem(EMC_SLOT, emcDisplay);
    }

    @EventHandler
    public void onDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (event.getView().getTitle().equals("Transmutation Table") && event.getInventory().getHolder() == null
                && event.getRawSlots().stream().anyMatch(slot -> slot < SIZE)) event.setCancelled(true);
    }

    private void transferStar(InventoryClickEvent event, Player player) {
        ItemStack star = event.getCursor();
        AlchemyItems.Item tier = AlchemyItems.identify(star);
        if (tier == null || tier.capacity == 0 || star.getAmount() != 1) return;
        PlayerData balance = dataManager.get(player.getUniqueId());
        long stored = AlchemyItems.charge(star, tier);
        if (event.getClick() == org.bukkit.event.inventory.ClickType.LEFT) {
            long amount = balance.wholeEmcUpTo(tier.capacity - stored);
            if (amount <= 0 || !balance.spendEmc(amount)) return;
            stored += amount;
        } else if (event.getClick() == org.bukkit.event.inventory.ClickType.RIGHT) {
            if (stored == 0) return;
            balance.addEmc(stored);
            stored = 0;
        } else return;

        AlchemyItems.setCharge(star, tier, stored);
        event.setCursor(star);
        updateBalance(event.getInventory(), balance);
        player.sendActionBar(ChatColor.LIGHT_PURPLE + tier.title + ": " + EMCEngine.formatEmc(stored)
                + " / " + EMCEngine.formatEmc(tier.capacity) + " EMC");
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals("Transmutation Table")) return;
        if (event.getInventory().getHolder() != null) return;

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0) return;

        if (slot >= SIZE) {
            if (event.isShiftClick() && event.getCurrentItem() != null) {
                event.setCancelled(true);
                burnStack(player, event.getCurrentItem());
            }
            return;
        }

        event.setCancelled(true);

        if (slot == STAR_SLOT) {
            transferStar(event, player);
            return;
        }

        if (slot == FURNACE_SLOT) {
            handleFurnace(event, player);
            return;
        }

        if (slot < ITEMS_PER_PAGE) {
            if (event.isLeftClick()) handleBuy(event, player, slot);
            return;
        }

        Integer page = playerPages.get(player.getUniqueId());
        if (page == null) return;

        if (slot == PREV_SLOT && page > 0) {
            open(player, page - 1);
        } else if (slot == NEXT_SLOT) {
            open(player, page + 1);
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        learnItem(player, event.getItem().getItemStack());
    }

    @EventHandler
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        learnItem(player, event.getRecipe().getResult());
    }

    private void learnItem(Player player, ItemStack item) {
        if (item == null || item.isEmpty()) return;

        TransmutableItem custom = matchTransmutable(item);
        if (custom != null) {
            dataManager.get(player.getUniqueId()).learnCustom(custom.key());
            return;
        }

        if (!item.getPersistentDataContainer().isEmpty()) return;
        Material mat = item.getType();
        if (mat != null && mat.isItem() && mat != Material.AIR && EMCEngine.has(mat)) {
            dataManager.get(player.getUniqueId()).learn(mat);
        }
    }

    private void handleFurnace(InventoryClickEvent event, Player player) {
        if (burn(player, event.getCursor())) {
            player.setItemOnCursor(null);
            refresh(player);
        }
    }

    private void burnStack(Player player, ItemStack stack) {
        if (burn(player, stack)) {
            stack.setAmount(0);
            refresh(player);
        }
    }

    private boolean burn(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        BigInteger earned = burnValue(stack);
        if (earned.signum() == 0) {
            player.sendActionBar(ChatColor.RED + "This item has no EMC value.");
            return false;
        }
        learnItem(player, stack);
        dataManager.get(player.getUniqueId()).addEmc(earned);
        player.playSound(player.getLocation(), Sound.BLOCK_FURNACE_FIRE_CRACKLE, 0.5f, 1.0f);
        player.sendActionBar(ChatColor.GREEN + "+" + EMCEngine.formatEmc(earned) + " EMC");
        return true;
    }

    private void handleBuy(InventoryClickEvent event, Player player, int slot) {
        ItemStack clicked = event.getView().getTopInventory().getItem(slot);
        if (clicked == null || clicked.isEmpty()) return;

        TransmutableItem custom = matchTransmutable(clicked);
        if (custom != null) {
            buyCustom(player, custom, event.isShiftClick());
            return;
        }

        Material mat = clicked.getType();
        Long emcValue = EMCEngine.get(mat);
        if (emcValue == null || emcValue <= 0) return;

        PlayerData data = dataManager.get(player.getUniqueId());
        int amount = 1;

        if (event.isShiftClick()) {
            int maxStack = mat.getMaxStackSize();
            long affordable = data.wholeEmcUpTo(Long.MAX_VALUE) / emcValue;
            amount = (int) Math.min(maxStack, Math.min(affordable, Integer.MAX_VALUE));
            if (amount == 0) {
                player.sendActionBar(ChatColor.RED + "Not enough EMC!");
                return;
            }
        }

        long cost = emcValue * amount;
        if (!data.spendEmc(cost)) {
            player.sendActionBar(ChatColor.RED + "Not enough EMC!");
            return;
        }

        finishPurchase(player, data, new ItemStack(mat, amount), emcValue, amount);
    }

    private void buyCustom(Player player, TransmutableItem custom, boolean shiftClick) {
        PlayerData data = dataManager.get(player.getUniqueId());
        long emcValue = custom.emc();
        ItemStack toGive = custom.creator().get();
        int amount = 1;

        if (shiftClick) {
            int maxStack = toGive.getMaxStackSize();
            long affordable = data.wholeEmcUpTo(Long.MAX_VALUE) / emcValue;
            amount = (int) Math.min(maxStack, Math.min(affordable, Integer.MAX_VALUE));
            if (amount == 0) {
                player.sendActionBar(ChatColor.RED + "Not enough EMC!");
                return;
            }
        }

        long cost = emcValue * amount;
        if (!data.spendEmc(cost)) {
            player.sendActionBar(ChatColor.RED + "Not enough EMC!");
            return;
        }

        toGive.setAmount(amount);
        finishPurchase(player, data, toGive, emcValue, amount);
    }

    private void finishPurchase(Player player, PlayerData data, ItemStack item, long price, int amount) {
        var leftover = player.getInventory().addItem(item);
        int rejected = leftover.values().stream().mapToInt(ItemStack::getAmount).sum();
        data.addEmc(price * rejected);
        if (amount == rejected) {
            player.sendActionBar(ChatColor.RED + "Inventory full!");
            return;
        }
        player.sendActionBar(ChatColor.GREEN + "-" + EMCEngine.formatEmc(price * (amount - rejected)) + " EMC");
        refresh(player);
    }

    private void refresh(Player player) {
        Integer page = playerPages.get(player.getUniqueId());
        open(player, page != null ? page : 0);
    }

    private ItemStack createArrow(String name, String lore) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(List.of(lore));
        item.setItemMeta(meta);
        return item;
    }

}
