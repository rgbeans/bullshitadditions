package com.rgbeans.bullshit.bullshitadditions;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class EnergyCondenser implements Listener {

    static final NamespacedKey BLOCK_KEY = new NamespacedKey("bullshitadditions", "energy_condenser");
    private static final NamespacedKey TARGET_KEY = new NamespacedKey("bullshitadditions", "condenser_target");
    private static final NamespacedKey EMC_KEY = new NamespacedKey("bullshitadditions", "condenser_emc");
    static final NamespacedKey ITEM_KEY = new NamespacedKey("bullshitadditions", "energy_condenser_item");

    private static final NamespacedKey EXACT_EMC = AlchemyItems.key("condenser_emc_exact");
    static final long EMC_VALUE = 42_011L;

    private static final int CONTROL_SIZE = 9;
    private static final int C_TARGET = 0;
    private static final int[] C_PROGRESS = {1, 2, 3, 4, 5, 6, 7};
    private static final int C_INFO = 8;

    private static final String CONTROL_TITLE = "Energy Condenser";

    private final JavaPlugin plugin;
    private final Map<UUID, Location> openControls = new HashMap<>();
    private final Set<Location> condenserLocations = ConcurrentHashMap.newKeySet();
    private BukkitTask processingTask;

    EnergyCondenser(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void startProcessing() {
        if (processingTask != null) return;
        processingTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllCondensers, 6L, 6L);
    }

    public void stopProcessing() {
        if (processingTask != null) {
            processingTask.cancel();
            processingTask = null;
        }
    }

    private void tickAllCondensers() {
        var stale = new java.util.ArrayList<Location>();
        for (Location loc : condenserLocations) {
            World world = loc.getWorld();
            if (world == null) { stale.add(loc); continue; }
            if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) continue;
            Block block = loc.getBlock();
            if (!isCondenserBlock(block)) { stale.add(loc); continue; }
            if (!(block.getState() instanceof Barrel barrel)) continue;

            processBarrel(barrel);
        }
        condenserLocations.removeAll(stale);
    }

    private record Target(ItemStack item, String name, long emc) {}

    private Target resolveTarget(String key) {
        if (key == null || key.isEmpty() || key.equals("none")) return null;
        String customKey = key.startsWith("custom/") ? key.substring("custom/".length()) : key;
        var custom = TransmutationTable.getTransmutable(customKey);
        if (custom != null) {
            ItemStack item = custom.creator().get();
            String name = item.getItemMeta().getDisplayName();
            return new Target(item, name.isEmpty() ? formatMaterialName(item.getType()) : name, custom.emc());
        }
        Material material = Material.getMaterial(key);
        if (material == null || !material.isItem() || material.isAir()) return null;
        Long emc = EMCEngine.get(material);
        return emc == null || emc <= 0 ? null : new Target(new ItemStack(material), formatMaterialName(material), emc);
    }

    private static BigInteger storedEmc(Barrel barrel) {
        var data = barrel.getPersistentDataContainer();
        String exact = data.get(EXACT_EMC, PersistentDataType.STRING);
        if (exact != null) {
            try {
                return new BigInteger(exact).max(BigInteger.ZERO);
            } catch (NumberFormatException ignored) {
                // Older condensers still store EMC as a long.
            }
        }
        return BigInteger.valueOf(Math.max(0L, data.getOrDefault(EMC_KEY, PersistentDataType.LONG, 0L)));
    }

    private void processBarrel(Barrel barrel) {
        Inventory inv = barrel.getSnapshotInventory();
        Target target = resolveTarget(barrel.getPersistentDataContainer().get(TARGET_KEY, PersistentDataType.STRING));
        BigInteger stored = storedEmc(barrel);
        boolean changed = false;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.isEmpty() || target != null && item.isSimilar(target.item())) continue;
            BigInteger value = TransmutationTable.burnValue(item);
            if (value.signum() <= 0) continue;
            stored = stored.add(value);
            inv.clear(i);
            changed = true;
        }

        if (target != null) {
            BigInteger price = BigInteger.valueOf(target.emc());
            while (stored.compareTo(price) >= 0) {
                int slot = findSpaceFor(inv, target.item());
                if (slot < 0) break;
                ItemStack existing = inv.getItem(slot);
                int count = existing == null || existing.isEmpty() ? 0 : existing.getAmount();
                int room = target.item().getMaxStackSize() - count;
                int amount = stored.divide(price).min(BigInteger.valueOf(room)).intValueExact();
                inv.setItem(slot, target.item().asQuantity(count + amount));
                stored = stored.subtract(price.multiply(BigInteger.valueOf(amount)));
                changed = true;
            }
        }

        if (!changed) return;
        barrel.getPersistentDataContainer().set(EXACT_EMC, PersistentDataType.STRING, stored.toString());
        barrel.getPersistentDataContainer().remove(EMC_KEY);
        updateBarrelName(barrel, target);
        barrel.update(false, false);
        refreshOpenControls(barrel);
    }

    private void updateBarrelName(Barrel barrel, Target target) {
        String name = ChatColor.DARK_PURPLE + "Energy Condenser";
        if (target != null) {
            name += " " + ChatColor.GRAY + "(Target: " + ChatColor.WHITE
                    + target.name() + ChatColor.GRAY + ")";
        }
        barrel.setCustomName(name);
    }

    private int findSpaceFor(Inventory inv, ItemStack prototype) {
        int firstEmpty = -1;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.isEmpty()) {
                if (firstEmpty < 0) firstEmpty = i;
                continue;
            }
            if (item.isSimilar(prototype) && item.getAmount() < prototype.getMaxStackSize()) {
                return i;
            }
        }
        return firstEmpty;
    }

    private void refreshOpenControls(Barrel barrel) {
        Location loc = barrel.getLocation();
        if (loc == null) return;

        String targetName = barrel.getPersistentDataContainer()
                .get(TARGET_KEY, PersistentDataType.STRING);
        BigInteger stored = storedEmc(barrel);

        for (var entry : openControls.entrySet()) {
            if (!entry.getValue().equals(loc)) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) continue;
            InventoryView view = player.getOpenInventory();
            if (view == null || !view.getTitle().equals(CONTROL_TITLE)) continue;
            fillControlPanel(view.getTopInventory(), stored, targetName);
        }
    }

    private void fillControlPanel(Inventory inv, BigInteger stored, String targetName) {
        Target target = resolveTarget(targetName);
        long targetEmc = target == null ? 0 : target.emc();
        inv.setItem(C_TARGET, target == null ? null : target.item());

        int filled = 0;
        int partial = -1;
        if (targetEmc > 0 && stored.signum() > 0) {
            double frac = stored.doubleValue() / targetEmc;
            filled = (int) (frac * C_PROGRESS.length);
            if (filled >= C_PROGRESS.length) {
                filled = C_PROGRESS.length;
            } else {
                double rem = (frac * C_PROGRESS.length) - filled;
                if (rem > 0.01) partial = filled;
            }
        }

        for (int i = 0; i < C_PROGRESS.length; i++) {
            Material mat;
            String pctText;
            if (i < filled) {
                mat = Material.LIME_STAINED_GLASS_PANE;
                pctText = ChatColor.GREEN + "Full";
            } else if (i == partial) {
                mat = Material.YELLOW_STAINED_GLASS_PANE;
                pctText = ChatColor.YELLOW + String.format("%.1f%%",
                        Math.min(100.0, stored.doubleValue() / targetEmc * 100.0));
            } else {
                mat = Material.GRAY_STAINED_GLASS_PANE;
                pctText = ChatColor.GRAY + "Empty";
            }
            ItemStack pane = new ItemStack(mat);
            ItemMeta meta = pane.getItemMeta();
            if (targetEmc > 0) {
                meta.setDisplayName(pctText);
                meta.setLore(List.of(
                        ChatColor.GRAY + EMCEngine.formatEmc(stored) + " / "
                                + EMCEngine.formatEmc(targetEmc) + " EMC"
                ));
            } else {
                meta.setDisplayName(ChatColor.GRAY + "No target set");
            }
            pane.setItemMeta(meta);
            inv.setItem(C_PROGRESS[i], pane);
        }

        ItemStack info = new ItemStack(Material.SUNFLOWER);
        ItemMeta infoMeta = info.getItemMeta();
        infoMeta.setDisplayName(ChatColor.GOLD + "Stored: " + ChatColor.WHITE + EMCEngine.formatEmc(stored));
        infoMeta.setLore(target != null
                ? List.of(ChatColor.GRAY + "Target: " + ChatColor.WHITE + target.name()
                    + " (" + EMCEngine.formatEmc(targetEmc) + " EMC)")
                : List.of(ChatColor.GRAY + "Target: " + ChatColor.RED + "Not set"));
        info.setItemMeta(infoMeta);
        inv.setItem(C_INFO, info);
    }

    public static ItemStack createItem() {
        ItemStack item = new ItemStack(Material.BARREL);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.DARK_PURPLE + "Energy Condenser");
        meta.setLore(List.of(
                ChatColor.GRAY + "Right-click to open storage",
                ChatColor.GRAY + "Sneak + right-click for controls",
                ChatColor.GRAY + "Works with hoppers for automation",
                ChatColor.DARK_GRAY + "Own EMC: " + EMCEngine.formatEmc(EMC_VALUE)
        ));
        AlchemyItems.skin(meta, "energy_condenser");
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(ITEM_KEY, PersistentDataType.BOOLEAN, true);
        item.setItemMeta(meta);
        return item;
    }

    static org.bukkit.inventory.RecipeChoice.ExactChoice recipeChoice() {
        ItemStack current = createItem();
        ItemStack legacy = current.clone();
        legacy.editMeta(meta -> meta.setCustomModelDataComponent(null));
        return new org.bukkit.inventory.RecipeChoice.ExactChoice(current, legacy);
    }

    public static boolean isItem(ItemStack item) {
        if (item == null || item.getType() != Material.BARREL || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(ITEM_KEY, PersistentDataType.BOOLEAN);
    }

    private boolean isCondenserBlock(Block block) {
        if (block.getType() != Material.BARREL) return false;
        if (!(block.getState() instanceof Barrel barrel)) return false;
        return barrel.getPersistentDataContainer().has(BLOCK_KEY, PersistentDataType.BOOLEAN);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (block.getType() != Material.BARREL) return;
        ItemStack placed = event.getItemInHand();
        if (isItem(placed) && block.getState() instanceof Barrel barrel) {
            barrel.setCustomName(ChatColor.DARK_PURPLE + "Energy Condenser");
            barrel.getPersistentDataContainer().set(BLOCK_KEY, PersistentDataType.BOOLEAN, true);
            barrel.getPersistentDataContainer().set(EMC_KEY, PersistentDataType.LONG, 0L);
            barrel.getPersistentDataContainer().set(TARGET_KEY, PersistentDataType.STRING, "");
            barrel.update(true, false);
            condenserLocations.add(block.getLocation());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent event) {
        if (!(event.getBlockState() instanceof Barrel barrel)
                || !barrel.getPersistentDataContainer().has(BLOCK_KEY, PersistentDataType.BOOLEAN)) return;
        Location location = event.getBlock().getLocation();
        condenserLocations.remove(location);
        openControls.values().removeIf(location::equals);
        for (var drop : event.getItems()) {
            if (drop.getItemStack().getType() == Material.BARREL) {
                drop.setItemStack(createItem());
                break;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || !isCondenserBlock(block)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();

        condenserLocations.add(block.getLocation());

        if (player.isSneaking()) {
            openControlPanel(player, block);
        } else {
            if (!(block.getState() instanceof Barrel barrel)) return;
            player.openInventory(barrel.getInventory());
            BigInteger stored = storedEmc(barrel);
            player.sendActionBar(ChatColor.GOLD + "EMC: " + ChatColor.WHITE + EMCEngine.formatEmc(stored));
        }
    }

    private void openControlPanel(Player player, Block block) {
        if (!(block.getState() instanceof Barrel barrel)) return;

        String targetName = barrel.getPersistentDataContainer()
                .get(TARGET_KEY, PersistentDataType.STRING);
        BigInteger stored = storedEmc(barrel);

        openControls.put(player.getUniqueId(), block.getLocation());

        Inventory inv = Bukkit.createInventory(null, CONTROL_SIZE, CONTROL_TITLE);
        fillControlPanel(inv, stored, targetName);
        player.openInventory(inv);
    }

    @EventHandler
    public void onControlDrag(InventoryDragEvent event) {
        if (!event.getView().getTitle().equals(CONTROL_TITLE)) return;
        for (int slot : event.getRawSlots()) {
            if (slot < CONTROL_SIZE) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onControlClose(InventoryCloseEvent event) {
        if (!event.getView().getTitle().equals(CONTROL_TITLE)) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        openControls.remove(player.getUniqueId());
    }

    @EventHandler
    public void onControlClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(CONTROL_TITLE)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int slot = event.getRawSlot();
        if (slot >= CONTROL_SIZE) {
            if (event.isShiftClick() || event.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);

        Location loc = openControls.get(player.getUniqueId());
        if (loc == null) return;
        Block block = loc.getBlock();
        if (!isCondenserBlock(block)) return;

        if (slot == C_TARGET) {
            handleControlTarget(player, block, event);
        }
    }

    private void handleControlTarget(Player player, Block block, InventoryClickEvent event) {
        ItemStack cursor = event.getCursor();
        if (cursor == null || cursor.isEmpty()) return;
        var custom = TransmutationTable.matchTransmutable(cursor);
        if (AlchemyItems.value(cursor) <= 0) {
            player.sendActionBar(ChatColor.RED + "This item has no EMC value!");
            return;
        }
        String targetKey = custom == null ? cursor.getType().name() : "custom/" + custom.key();
        Target target = resolveTarget(targetKey);
        if (target == null) {
            player.sendActionBar(ChatColor.RED + "This item has no EMC value!");
            return;
        }

        setTargetString(block, targetKey);

        player.sendActionBar(ChatColor.GREEN + "Target: " + target.name()
                + " (" + EMCEngine.formatEmc(target.emc()) + " EMC)");
        player.playSound(player.getLocation(), Sound.BLOCK_END_PORTAL_FRAME_FILL, 0.5f, 1.2f);

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (openControls.get(player.getUniqueId()) == null) return;
            if (!isCondenserBlock(block)) return;
            if (!(block.getState() instanceof Barrel barrel)) return;
            String tn = barrel.getPersistentDataContainer().get(TARGET_KEY, PersistentDataType.STRING);
            BigInteger emc = storedEmc(barrel);
            fillControlPanel(event.getView().getTopInventory(), emc, tn);
        });
    }

    @EventHandler
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        if (event.getDestination().getHolder(false) instanceof Barrel barrel
                && barrel.getPersistentDataContainer().has(BLOCK_KEY, PersistentDataType.BOOLEAN)) {
            ItemStack item = event.getItem();
            if (item != null && !item.isEmpty() && TransmutationTable.burnValue(item).signum() <= 0) {
                event.setCancelled(true);
            }
        }
    }

    private void setTargetString(Block block, String target) {
        if (!(block.getState() instanceof Barrel barrel)) return;
        barrel.getPersistentDataContainer().set(TARGET_KEY, PersistentDataType.STRING, target);
        barrel.update(true, false);
    }

    private String formatMaterialName(Material mat) {
        String name = mat.name().toLowerCase().replace('_', ' ');
        StringBuilder sb = new StringBuilder();
        for (String word : name.split(" ")) {
            if (!word.isEmpty()) {
                sb.append(Character.toUpperCase(word.charAt(0)));
                sb.append(word.substring(1));
                sb.append(' ');
            }
        }
        return sb.toString().trim();
    }
}
