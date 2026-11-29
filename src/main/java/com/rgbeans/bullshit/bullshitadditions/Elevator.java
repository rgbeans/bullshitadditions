package com.rgbeans.bullshit.bullshitadditions;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

final class Elevator implements Listener {
    static final NamespacedKey KEY = new NamespacedKey("bullshitadditions", "elevator");
    static final Material MATERIAL = Material.WHITE_WOOL;
    private static final int MAX_DISTANCE = 20;

    private final Plugin plugin;

    Elevator(Plugin plugin) {
        this.plugin = plugin;
    }

    static ItemStack createItem() {
        ItemStack item = new ItemStack(MATERIAL);
        item.editMeta(meta -> {
            meta.displayName(Component.text("Elevator", NamedTextColor.AQUA));
            meta.lore(List.of(Component.text("Jump to go up", NamedTextColor.GRAY),
                    Component.text("Sneak to go down", NamedTextColor.GRAY)));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.BOOLEAN, true);
        });
        return item;
    }

    private static NamespacedKey positionKey(Block block) {
        return new NamespacedKey(KEY.getNamespace(),
                "elevator/" + (block.getX() & 15) + "/" + block.getY() + "/" + (block.getZ() & 15));
    }

    static boolean isElevator(Block block) {
        return block.getType() == MATERIAL && hasMarker(block);
    }

    private static boolean hasMarker(Block block) {
        return block.getChunk().getPersistentDataContainer().has(positionKey(block), PersistentDataType.BOOLEAN);
    }

    private static void clearMarker(Block block) {
        block.getChunk().getPersistentDataContainer().remove(positionKey(block));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (block.getType() != MATERIAL) return;
        if (event.getItemInHand().getPersistentDataContainer().has(KEY, PersistentDataType.BOOLEAN)) {
            block.getChunk().getPersistentDataContainer().set(positionKey(block), PersistentDataType.BOOLEAN, true);
        } else {
            clearMarker(block);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakWithoutDrops(BlockBreakEvent event) {
        if ((!event.isDropItems() || event.getPlayer().getGameMode() == GameMode.CREATIVE)
                && isElevator(event.getBlock())) {
            clearMarker(event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        if (event.getBlockState().getType() != MATERIAL || !hasMarker(event.getBlock())) return;
        clearMarker(event.getBlock());
        for (var drop : event.getItems()) {
            if (drop.getItemStack().getType() == MATERIAL) drop.setItemStack(createItem());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (isElevator(event.getBlock())) clearMarker(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        event.blockList().stream().filter(Elevator::isElevator).forEach(Elevator::clearMarker);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        event.blockList().stream().filter(Elevator::isElevator).forEach(Elevator::clearMarker);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) {
        if (event.getBlocks().stream().anyMatch(Elevator::isElevator)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) {
        if (event.getBlocks().stream().anyMatch(Elevator::isElevator)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJump(PlayerJumpEvent event) {
        Player player = event.getPlayer();
        Location from = event.getFrom();
        if (standingElevator(from) == null) return;

        // Paper processes the jump's movement packet after dispatching this event.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (event.isCancelled() || !player.isOnline() || player.getWorld() != from.getWorld()) return;
            Location current = player.getLocation();
            if (current.getBlockX() == from.getBlockX() && current.getBlockZ() == from.getBlockZ()
                    && Math.abs(current.getY() - from.getY()) < 1.5) {
                travel(player, from, 1);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        if (event.isSneaking() && player.isOnGround()) travel(player, player.getLocation(), -1);
    }

    private static Block standingElevator(Location from) {
        double feet = from.getY();
        int floor = (int) Math.floor(feet - 0.01);
        var world = from.getWorld();
        if (Math.abs(feet - (floor + 1)) > 0.02
                || floor < world.getMinHeight() || floor >= world.getMaxHeight()) return null;
        Block block = world.getBlockAt(from.getBlockX(), floor, from.getBlockZ());
        return isElevator(block) ? block : null;
    }

    private void travel(Player player, Location from, int direction) {
        if (player.isInsideVehicle() || player.isFlying() || player.getGameMode() == GameMode.SPECTATOR) return;
        Block source = standingElevator(from);
        if (source == null) return;
        var world = source.getWorld();
        int x = source.getX();
        int z = source.getZ();
        int floor = source.getY();

        for (int distance = 1; distance <= MAX_DISTANCE; distance++) {
            int y = floor + distance * direction;
            if (y < world.getMinHeight() || y + 2 >= world.getMaxHeight()) continue;
            if (!isElevator(world.getBlockAt(x, y, z))
                    || !world.getBlockAt(x, y + 1, z).isEmpty()
                    || !world.getBlockAt(x, y + 2, z).isEmpty()) continue;

            Location destination = new Location(world, x + 0.5, y + 1, z + 0.5, from.getYaw(), from.getPitch());
            if (world.getWorldBorder().isInside(destination)
                    && player.teleport(destination, PlayerTeleportEvent.TeleportCause.PLUGIN)) {
                player.setFallDistance(0);
            }
            return;
        }
    }
}
