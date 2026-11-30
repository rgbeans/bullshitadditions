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
        boolean matches(ItemStack item) {
            if (item == null || item.getType() != material || !item.hasItemMeta()) return false;
            return item.getItemMeta().getPersistentDataContainer().has(pdcKey, PersistentDataType.BOOLEAN);
        }
    }

    private static final Map<String, TransmutableItem> TRANSMUTABLE = new LinkedHashMap<>();

    public static void registerTransmutable(TransmutableItem item) {
        TRANSMUTABLE.put(item.key(), item);
    }

    public static TransmutableItem getTransmutable(String key) {
        return TRANSMUTABLE.get(key);
    }

    static TransmutableItem matchTransmutable(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        for (TransmutableItem ti : TRANSMUTABLE.values()) {
            if (ti.matches(item)) return ti;
        }
        return null;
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

        if (AlchemyItems.identify(item) != null) return;
        Material mat = item.getType();
        if (mat != null && mat.isItem() && mat != Material.AIR && EMCEngine.has(mat)) {
            dataManager.get(player.getUniqueId()).learn(mat);
        }
    }

    private void handleFurnace(InventoryClickEvent event, Player player) {
        ItemStack cursor = event.getCursor();
        if (cursor == null || cursor.isEmpty()) return;

        TransmutableItem custom = matchTransmutable(cursor);
        if (custom != null) {
            PlayerData data = dataManager.get(player.getUniqueId());
            int amount = cursor.getAmount();
            long earned = custom.emc() * amount;
            data.learnCustom(custom.key());
            data.addEmc(earned);
            event.setCursor(null);

            player.playSound(player.getLocation(), Sound.BLOCK_FURNACE_FIRE_CRACKLE, 0.5f, 1.0f);
            player.sendActionBar(ChatColor.GREEN + "+" + EMCEngine.formatEmc(earned) + " EMC");
            refresh(player);
            return;
        }

        Material mat = cursor.getType();
        if (hasCustomMeta(cursor)) {
            player.sendActionBar(ChatColor.RED + "Custom items cannot be burned!");
            return;
        }
        Long emcValue = EMCEngine.get(mat);
        if (emcValue == null) {
            player.sendActionBar(ChatColor.RED + "This item has no EMC value!");
            return;
        }

        PlayerData data = dataManager.get(player.getUniqueId());
        int amount = cursor.getAmount();
        long earned = emcValue * amount;
        data.learn(mat);
        data.addEmc(earned);
        event.setCursor(null);

        player.playSound(player.getLocation(), Sound.BLOCK_FURNACE_FIRE_CRACKLE, 0.5f, 1.0f);
        player.sendActionBar(ChatColor.GREEN + "+" + EMCEngine.formatEmc(earned) + " EMC");

        refresh(player);
    }

    private void burnStack(Player player, ItemStack stack) {
        TransmutableItem custom = matchTransmutable(stack);
        if (custom != null) {
            PlayerData data = dataManager.get(player.getUniqueId());
            int amount = stack.getAmount();
            long earned = custom.emc() * amount;
            data.learnCustom(custom.key());
            data.addEmc(earned);
            stack.setAmount(0);

            player.playSound(player.getLocation(), Sound.BLOCK_FURNACE_FIRE_CRACKLE, 0.5f, 1.0f);
            player.sendActionBar(ChatColor.GREEN + "+" + EMCEngine.formatEmc(earned) + " EMC");
            refresh(player);
            return;
        }

        Material mat = stack.getType();
        if (hasCustomMeta(stack)) {
            player.sendActionBar(ChatColor.RED + "Renamed or custom items cannot be burned!");
            return;
        }
        Long emcValue = EMCEngine.get(mat);
        if (emcValue == null) {
            player.sendActionBar(ChatColor.RED + "This item has no EMC value!");
            return;
        }

        PlayerData data = dataManager.get(player.getUniqueId());
        int amount = stack.getAmount();
        long earned = emcValue * amount;
        data.learn(mat);
        data.addEmc(earned);
        stack.setAmount(0);

        player.playSound(player.getLocation(), Sound.BLOCK_FURNACE_FIRE_CRACKLE, 0.5f, 1.0f);
        player.sendActionBar(ChatColor.GREEN + "+" + EMCEngine.formatEmc(earned) + " EMC");
        refresh(player);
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
        if (emcValue == null) return;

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

        ItemStack toGive = new ItemStack(mat, amount);
        HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(toGive);
        if (!leftover.isEmpty()) {
            data.addEmc(cost);
            player.sendActionBar(ChatColor.RED + "Inventory full!");
            return;
        }

        player.sendActionBar(ChatColor.GREEN + "-" + EMCEngine.formatEmc(cost) + " EMC");
        refresh(player);
    }

    private void buyCustom(Player player, TransmutableItem custom, boolean shiftClick) {
        PlayerData data = dataManager.get(player.getUniqueId());
        long emcValue = custom.emc();
        int amount = 1;

        if (shiftClick) {
            int maxStack = custom.material().getMaxStackSize();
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

        ItemStack toGive = custom.creator().get();
        toGive.setAmount(amount);
        HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(toGive);
        if (!leftover.isEmpty()) {
            data.addEmc(cost);
            player.sendActionBar(ChatColor.RED + "Inventory full!");
            return;
        }

        player.sendActionBar(ChatColor.GREEN + "-" + EMCEngine.formatEmc(cost) + " EMC");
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

    private boolean hasCustomMeta(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.hasDisplayName() || meta.hasLore() || !meta.getPersistentDataContainer().isEmpty();
    }
}
