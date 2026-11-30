package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class PersonalEmcLink implements Listener {
    private static final NamespacedKey OWNER = AlchemyItems.key("personal_emc_link_owner");
    private static final NamespacedKey OUTPUT = AlchemyItems.key("personal_emc_link_output");
    private static final String DRAIN = "";
    private static final int OUTPUT_SLOT = 0;

    private final JavaPlugin plugin;
    private final PlayerDataManager data;
    private final Set<Location> pending = new HashSet<>();
    private final Set<Location> exporters = new HashSet<>();
    private final Set<UUID> dirtyAccounts = new HashSet<>();

    PersonalEmcLink(JavaPlugin plugin, PlayerDataManager data) {
        this.plugin = plugin;
        this.data = data;
    }

    void start() {
        for (var world : plugin.getServer().getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) queueChunk(chunk);
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> exporters.removeIf(location -> !produce(location)), 20, 20);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::saveCredits, 200, 200);
    }

    private static UUID owner(BlockState state) {
        if (!(state instanceof Barrel barrel)) return null;
        String id = barrel.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING);
        if (id == null) return null;
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean isLink(Block block) {
        return block.getType() == Material.BARREL && owner(block.getState(false)) != null;
    }

    private void queue(Inventory inventory) {
        // Inventory events precede the actual inventory change.
        if (inventory.getType() == InventoryType.BARREL && inventory.getHolder(false) instanceof Barrel barrel && owner(barrel) != null) queue(barrel.getLocation());
    }

    private void queue(Location location) {
        if (pending.isEmpty()) plugin.getServer().getScheduler().runTask(plugin, this::processPending);
        pending.add(location);
    }

    private void processPending() {
        for (Location location : pending) {
            Barrel barrel = loadedBarrel(location);
            UUID owner = owner(barrel);
            if (owner == null || output(barrel) != null) continue;

            Inventory inventory = barrel.getInventory();
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                ItemStack item = inventory.getItem(slot);
                long unit = value(item);
                if (unit <= 0 || unit > Long.MAX_VALUE / item.getAmount()) continue;
                data.get(owner).addEmc(unit * item.getAmount());
                inventory.clear(slot);
                dirtyAccounts.add(owner);
            }
        }
        pending.clear();
    }

    private void saveCredits() {
        for (UUID owner : dirtyAccounts) data.save(owner);
        dirtyAccounts.clear();
    }

    private static Barrel loadedBarrel(Location location) {
        if (!location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) return null;
        return location.getBlock().getState(false) instanceof Barrel barrel ? barrel : null;
    }

    private static String output(Barrel barrel) {
        return barrel.getPersistentDataContainer().get(OUTPUT, PersistentDataType.STRING);
    }

    private record Product(ItemStack item, long price) {}

    private static Product product(String key) {
        if (key.startsWith("custom/")) {
            var custom = TransmutationTable.getTransmutable(key.substring("custom/".length()));
            return custom == null || custom.emc() <= 0 ? null : new Product(custom.creator().get(), custom.emc());
        }
        Material material = Material.getMaterial(key);
        if (material == null || material.isAir() || !material.isItem()) return null;
        Long emc = EMCEngine.get(material);
        return emc == null || emc <= 0 ? null : new Product(new ItemStack(material), emc);
    }

    private boolean produce(Location location) {
        Barrel barrel = loadedBarrel(location);
        UUID owner = owner(barrel);
        if (owner == null) return false;
        String target = output(barrel);
        if (target == null) return false;

        Inventory inventory = barrel.getInventory();
        if (target.equals(DRAIN)) {
            if (!inventory.isEmpty()) return true;
            barrel.getPersistentDataContainer().remove(OUTPUT);
            return !barrel.update(false, false);
        }

        Product product = product(target);
        if (product == null) return true;
        ItemStack stock = inventory.getItem(OUTPUT_SLOT);
        int count = 0;
        if (stock != null && !stock.isEmpty()) {
            if (!stock.isSimilar(product.item())) return true;
            count = stock.getAmount();
        }
        int room = Math.min(product.item().getMaxStackSize(), inventory.getMaxStackSize()) - count;
        if (room <= 0) return true;
        PlayerData balance = data.get(owner);
        int amount = (int) Math.min(room, balance.wholeEmcUpTo(Long.MAX_VALUE) / product.price());
        if (amount > 0 && balance.spendEmc(product.price() * amount)) {
            inventory.setItem(OUTPUT_SLOT, product.item().asQuantity(count + amount));
            dirtyAccounts.add(owner);
        }
        return true;
    }

    private static long value(ItemStack item) {
        if (item == null || item.isEmpty()) return 0;
        TransmutationTable.TransmutableItem custom = TransmutationTable.matchTransmutable(item);
        return custom == null ? AlchemyItems.value(item) : custom.emc();
    }

    private void queueChunk(Chunk chunk) {
        for (BlockState state : chunk.getTileEntities()) {
            if (state instanceof Barrel barrel && owner(barrel) != null) {
                if (output(barrel) == null) queue(state.getLocation());
                else exporters.add(state.getLocation());
            }
        }
    }

    @EventHandler
    public void onChunk(ChunkLoadEvent event) {
        queueChunk(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!AlchemyItems.Item.LINK.matches(event.getItemInHand())
                || !(event.getBlockPlaced().getState() instanceof Barrel barrel)) return;
        barrel.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, event.getPlayer().getUniqueId().toString());
        barrel.customName(Component.text(AlchemyItems.Item.LINK.title, NamedTextColor.AQUA));
        barrel.update(false, false);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onConfigure(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.useInteractedBlock() == Event.Result.DENY || !event.getPlayer().isSneaking()) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.BARREL || !(block.getState() instanceof Barrel barrel)) return;
        Player player = event.getPlayer();
        if (!player.getUniqueId().equals(owner(barrel))) return;
        event.setCancelled(true);

        ItemStack sample = event.getItem();
        String current = output(barrel);
        if (sample == null || sample.isEmpty()) {
            boolean empty = barrel.getInventory().isEmpty();
            if (current == null || empty) {
                barrel.getPersistentDataContainer().remove(OUTPUT);
                if (barrel.update(false, false)) tell(player, "Personal EMC Link is accepting deposits.");
            } else {
                barrel.getPersistentDataContainer().set(OUTPUT, PersistentDataType.STRING, DRAIN);
                if (barrel.update(false, false)) {
                    exporters.add(barrel.getLocation());
                    tell(player, "Take the remaining output to resume deposits.");
                }
            }
            return;
        }

        var custom = TransmutationTable.matchTransmutable(sample);
        if (value(sample) <= 0) {
            tell(player, "Hold an item with an EMC value to select it.");
            return;
        }
        if (current == null && !barrel.getInventory().isEmpty()) {
            tell(player, "Empty the deposit inventory before selecting output.");
            return;
        }
        String key = custom == null ? sample.getType().name() : "custom/" + custom.key();
        barrel.getPersistentDataContainer().set(OUTPUT, PersistentDataType.STRING, key);
        if (barrel.update(false, false)) {
            exporters.add(barrel.getLocation());
            tell(player, "Output selected. Previous output stays available until collected.");
        }
    }

    private static void tell(Player player, String message) {
        player.sendActionBar(Component.text(message, NamedTextColor.AQUA));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Barrel barrel)) return;
        UUID owner = owner(barrel);
        if (owner == null) return;
        if (!owner.equals(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            if (event.getPlayer() instanceof Player player) {
                player.sendActionBar(Component.text("This Personal EMC Link belongs to another player.", NamedTextColor.RED));
            }
            return;
        }
        queue(barrel.getLocation());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (event.getBlock().getType() != Material.BARREL) return;
        UUID owner = owner(event.getBlock().getState(false));
        if (owner != null && !owner.equals(event.getPlayer().getUniqueId()) && !event.getPlayer().isOp()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        if (owner(event.getBlockState()) == null) return;
        for (var drop : event.getItems()) {
            if (drop.getItemStack().getType() == Material.BARREL) {
                drop.setItemStack(AlchemyItems.Item.LINK.create());
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(BlockExplodeEvent event) {
        event.blockList().removeIf(PersonalEmcLink::isLink);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent event) {
        event.blockList().removeIf(PersonalEmcLink::isLink);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getType() != InventoryType.BARREL || !(top.getHolder(false) instanceof Barrel barrel) || owner(barrel) == null) return;
        if (output(barrel) == null) {
            queue(barrel.getLocation());
            return;
        }
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                || event.getClickedInventory() != null && event.getClickedInventory().equals(top) && !isWithdrawal(event.getAction())
                || event.getClickedInventory() != null && event.getClickedInventory().equals(event.getView().getBottomInventory())
                && event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) event.setCancelled(true);
    }

    private static boolean isWithdrawal(InventoryAction action) {
        return switch (action) {
            case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME, MOVE_TO_OTHER_INVENTORY,
                    DROP_ALL_SLOT, DROP_ONE_SLOT, NOTHING -> true;
            default -> false;
        };
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getType() != InventoryType.BARREL || !(top.getHolder(false) instanceof Barrel barrel) || owner(barrel) == null) return;
        if (output(barrel) == null) queue(barrel.getLocation());
        else if (event.getRawSlots().stream().anyMatch(slot -> slot < top.getSize())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTransfer(InventoryMoveItemEvent event) {
        if (event.getSource().getHolder(false) instanceof Barrel barrel && owner(barrel) != null && output(barrel) == null) {
            event.setCancelled(true);
            return;
        }
        if (event.getDestination().getHolder(false) instanceof Barrel destination && owner(destination) != null
                && (output(destination) != null || value(event.getItem()) <= 0)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeposit(InventoryMoveItemEvent event) {
        queue(event.getDestination());
    }
}
