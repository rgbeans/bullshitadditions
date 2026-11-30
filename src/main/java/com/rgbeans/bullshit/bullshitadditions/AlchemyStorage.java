package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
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
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class AlchemyStorage implements Listener {
    private static final int SIZE = 54;
    private static final org.bukkit.NamespacedKey CONTENTS = AlchemyItems.key("alchemical_chest_items");
    private final PlayerDataManager data;
    private final Map<Location, Storage> chests = new HashMap<>();
    private final Map<UUID, Storage> pouches = new HashMap<>();

    private static final class Storage implements InventoryHolder {
        final Location location;
        final UUID owner;
        final Inventory inventory;

        Storage(Location location, UUID owner, ItemStack[] contents) {
            this.location = location;
            this.owner = owner;
            inventory = Bukkit.createInventory(this, SIZE,
                    Component.text(location == null ? "Alchemical Pouch" : "Alchemical Chest"));
            if (contents != null && contents.length == SIZE) inventory.setContents(contents);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    AlchemyStorage(PlayerDataManager data) {
        this.data = data;
    }

    private static boolean isChest(org.bukkit.block.BlockState state) {
        return state instanceof Barrel barrel && barrel.getPersistentDataContainer()
                .has(AlchemyItems.Item.CHEST.key, PersistentDataType.BOOLEAN);
    }

    private static boolean isChest(Block block) {
        return block.getType() == Material.BARREL && isChest(block.getState(false));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!AlchemyItems.Item.CHEST.matches(event.getItemInHand())
                || !(event.getBlockPlaced().getState() instanceof Barrel barrel)) return;
        barrel.getPersistentDataContainer().set(AlchemyItems.Item.CHEST.key, PersistentDataType.BOOLEAN, true);
        barrel.customName(Component.text("Alchemical Chest"));
        barrel.update(false, false);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()
                || event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY) return;
        var player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block != null && isChest(block)) {
            event.setCancelled(true);
            var location = block.getLocation();
            Storage storage = chests.computeIfAbsent(location, ignored -> new Storage(location, null,
                    readChest((Barrel) block.getState(false))));
            player.openInventory(storage.inventory);
        } else if (AlchemyItems.Item.POUCH.matches(event.getItem())) {
            event.setCancelled(true);
            UUID owner = player.getUniqueId();
            Storage storage = pouches.computeIfAbsent(owner,
                    ignored -> new Storage(null, owner, data.get(owner).pouch()));
            player.openInventory(storage.inventory);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Storage storage)) return;
        save(storage);
        if (storage.inventory.getViewers().stream().allMatch(viewer -> viewer.equals(event.getPlayer()))) {
            if (storage.location != null) chests.remove(storage.location, storage);
            else pouches.remove(storage.owner, storage);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Storage storage = chests.get(event.getBlock().getLocation());
        if (storage != null) close(storage);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent event) {
        if (!isChest(event.getBlockState())) return;
        for (var drop : event.getItems()) {
            if (drop.getItemStack().getType() == Material.BARREL) {
                drop.setItemStack(AlchemyItems.Item.CHEST.create());
                for (ItemStack stored : readChest((Barrel) event.getBlockState())) {
                    if (stored != null && !stored.isEmpty()) {
                        drop.getWorld().dropItemNaturally(drop.getLocation(), stored);
                    }
                }
                break;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(BlockExplodeEvent event) {
        event.blockList().removeIf(AlchemyStorage::isChest);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent event) {
        event.blockList().removeIf(AlchemyStorage::isChest);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(ChunkUnloadEvent event) {
        var chunk = event.getChunk();
        for (Storage storage : List.copyOf(chests.values())) {
            Location location = storage.location;
            if (location.getWorld().equals(chunk.getWorld()) && location.getBlockX() >> 4 == chunk.getX()
                    && location.getBlockZ() >> 4 == chunk.getZ()) close(storage);
        }
    }

    void stop() {
        List.copyOf(chests.values()).forEach(this::close);
        List.copyOf(pouches.values()).forEach(this::close);
    }

    private void close(Storage storage) {
        save(storage);
        List.copyOf(storage.inventory.getViewers()).forEach(HumanEntity::closeInventory);
        if (storage.location != null) chests.remove(storage.location, storage);
        else pouches.remove(storage.owner, storage);
    }

    private void save(Storage storage) {
        ItemStack[] contents = storage.inventory.getContents();
        if (storage.location == null) {
            data.get(storage.owner).setPouch(contents);
            data.save(storage.owner);
        } else if (storage.location.getBlock().getState() instanceof Barrel barrel && isChest(barrel)) {
            barrel.getPersistentDataContainer().set(CONTENTS, PersistentDataType.BYTE_ARRAY,
                    ItemStack.serializeItemsAsBytes(contents));
            barrel.update(false, false);
        }
    }

    private static ItemStack[] readChest(Barrel barrel) {
        byte[] bytes = barrel.getPersistentDataContainer().get(CONTENTS, PersistentDataType.BYTE_ARRAY);
        return bytes == null ? new ItemStack[SIZE] : ItemStack.deserializeItemsFromBytes(bytes);
    }
}
