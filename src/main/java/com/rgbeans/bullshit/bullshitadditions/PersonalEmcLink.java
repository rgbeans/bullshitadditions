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
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class PersonalEmcLink implements Listener {
    private static final NamespacedKey OWNER = AlchemyItems.key("personal_emc_link_owner");

    private final JavaPlugin plugin;
    private final PlayerDataManager data;
    private final Set<Location> pending = new HashSet<>();
    private final Set<UUID> dirtyAccounts = new HashSet<>();

    PersonalEmcLink(JavaPlugin plugin, PlayerDataManager data) {
        this.plugin = plugin;
        this.data = data;
    }

    void start() {
        for (var world : plugin.getServer().getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) queueChunk(chunk);
        }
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
            var world = location.getWorld();
            if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) continue;
            if (!(location.getBlock().getState(false) instanceof Barrel barrel)) continue;
            UUID owner = owner(barrel);
            if (owner == null) continue;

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

    private static long value(ItemStack item) {
        if (item == null || item.isEmpty()) return 0;
        TransmutationTable.TransmutableItem custom = TransmutationTable.matchTransmutable(item);
        return custom == null ? AlchemyItems.value(item) : custom.emc();
    }

    private void queueChunk(Chunk chunk) {
        for (BlockState state : chunk.getTileEntities()) {
            if (owner(state) != null) queue(state.getLocation());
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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        queue(event.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        queue(event.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTransfer(InventoryMoveItemEvent event) {
        if (event.getSource().getHolder(false) instanceof Barrel barrel && owner(barrel) != null) {
            event.setCancelled(true);
        } else if (event.getDestination().getHolder(false) instanceof Barrel destination && owner(destination) != null
                && value(event.getItem()) <= 0) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeposit(InventoryMoveItemEvent event) {
        queue(event.getDestination());
    }
}
