package com.rgbeans.bullshit.bullshitadditions;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.event.player.PlayerPickBlockEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent.RespawnReason;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class Gravestones implements Listener {
    private final NamespacedKey latestGraveKey;
    private final NamespacedKey ownerKey;
    private final NamespacedKey itemsKey;
    private final NamespacedKey experienceKey;
    private final NamespacedKey pendingNoticeKey;
    private final NamespacedKey noticeCoordinatesKey;
    private final NamespacedKey noticeWorldKey;
    private final Bullshitadditions plugin;

    Gravestones(Bullshitadditions plugin) {
        this.plugin = plugin;
        latestGraveKey = new NamespacedKey(plugin, "latest_grave");
        ownerKey = new NamespacedKey(plugin, "grave_owner");
        itemsKey = new NamespacedKey(plugin, "grave_items");
        experienceKey = new NamespacedKey(plugin, "grave_experience");
        pendingNoticeKey = new NamespacedKey(plugin, "pending_grave_notice");
        noticeCoordinatesKey = new NamespacedKey(plugin, "grave_coordinates");
        noticeWorldKey = new NamespacedKey(plugin, "grave_world");
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                if (player.isSneaking() && player.isOnGround() && !player.isDead()
                        && player.getGameMode() != GameMode.SPECTATOR && !player.isInsideVehicle()) {
                    reclaim(player);
                }
            }
        }, 1L, 1L);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        var playerData = player.getPersistentDataContainer();
        var notice = playerData.getAdapterContext().newPersistentDataContainer();
        Block block = nearestAir(player.getLocation());
        if (block == null) {
            playerData.set(pendingNoticeKey, PersistentDataType.TAG_CONTAINER, notice);
            return;
        }

        var items = event.getKeepInventory()
                ? Arrays.stream(player.getInventory().getContents()).filter(item -> item != null && !item.isEmpty()).toList()
                : event.getDrops();
        byte[] storedItems = ItemStack.serializeItemsAsBytes(items);
        int experience = player.calculateTotalExperiencePoints();

        BlockState original = block.getState();
        block.setType(Material.PLAYER_HEAD, false);
        try {
            Skull skull = (Skull) block.getState();
            skull.setPlayerProfile(player.getPlayerProfile());
            var data = skull.getPersistentDataContainer();
            data.set(ownerKey, PersistentDataType.STRING, player.getUniqueId().toString());
            data.set(itemsKey, PersistentDataType.BYTE_ARRAY, storedItems);
            data.set(experienceKey, PersistentDataType.INTEGER, experience);
            if (!skull.update(false, false)) {
                original.update(true, false);
                return;
            }
        } catch (RuntimeException failure) {
            original.update(true, false);
            throw failure;
        }

        var latest = playerData.getAdapterContext().newPersistentDataContainer();
        latest.set(noticeWorldKey, PersistentDataType.STRING, block.getWorld().getUID().toString());
        latest.set(noticeCoordinatesKey, PersistentDataType.INTEGER_ARRAY,
                new int[]{block.getX(), block.getY(), block.getZ()});
        playerData.set(latestGraveKey, PersistentDataType.TAG_CONTAINER, latest);

        event.setKeepInventory(false);
        event.getDrops().clear();
        event.setKeepLevel(false);
        event.setShouldDropExperience(false);
        event.setDroppedExp(0);
        event.setNewExp(0);
        event.setNewLevel(0);
        event.setNewTotalExp(0);
        String coordinates = "x: " + block.getX() + " y:" + block.getY() + " z:" + block.getZ();
        notice.set(noticeCoordinatesKey, PersistentDataType.STRING, coordinates);
        notice.set(noticeWorldKey, PersistentDataType.STRING, block.getWorld().getName());
        playerData.set(pendingNoticeKey, PersistentDataType.TAG_CONTAINER, notice);
    }

    @EventHandler
    public void onPostRespawn(PlayerPostRespawnEvent event) {
        if (event.getRespawnReason() != RespawnReason.DEATH) return;
        Player player = event.getPlayer();
        var playerData = player.getPersistentDataContainer();
        var notice = playerData.get(pendingNoticeKey, PersistentDataType.TAG_CONTAINER);
        if (notice == null) return;
        playerData.remove(pendingNoticeKey);

        String coordinates = notice.get(noticeCoordinatesKey, PersistentDataType.STRING);
        String world = notice.get(noticeWorldKey, PersistentDataType.STRING);
        if (coordinates == null || world == null) {
            player.sendMessage(Component.text("No air block was available for your gravestone."));
            return;
        }

        player.sendMessage(Component.text("Gravestone at " + coordinates + " in " + world
                + ". Stand on your head and crouch to reclaim it."));
        ItemStack paper = new ItemStack(Material.PAPER);
        paper.editMeta(meta -> {
            meta.customName(Component.text(coordinates).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text(world).decoration(TextDecoration.ITALIC, false)));
        });
        for (ItemStack excess : player.getInventory().addItem(paper).values()) {
            player.getWorld().dropItem(player.getLocation(), excess, item -> item.setOwner(player.getUniqueId()));
        }
    }

    private void reclaim(Player player) {
        Location feet = player.getLocation();
        // A floor skull's collision surface is half a block above its base.
        if (Math.abs(feet.getY() - feet.getBlockY() - 0.5) > 0.03125) return;
        Block block = feet.getBlock();
        Skull skull = graveAt(block);
        if (skull == null) return;

        var data = skull.getPersistentDataContainer();
        if (!player.getUniqueId().toString().equals(data.get(ownerKey, PersistentDataType.STRING))) return;
        byte[] storedItems = data.get(itemsKey, PersistentDataType.BYTE_ARRAY);
        if (storedItems == null) return;
        ItemStack[] items = ItemStack.deserializeItemsFromBytes(storedItems);
        int experience = data.getOrDefault(experienceKey, PersistentDataType.INTEGER, 0);

        block.setType(Material.AIR, false);
        for (ItemStack item : items) {
            if (item == null || item.isEmpty()) continue;
            for (ItemStack excess : player.getInventory().addItem(item).values()) {
                block.getWorld().dropItem(feet, excess);
            }
        }
        if (experience > 0) player.giveExp(experience, false);
    }

    void teleportToLatest(Player player) {
        var latest = player.getPersistentDataContainer().get(latestGraveKey, PersistentDataType.TAG_CONTAINER);
        Location location = player.getLastDeathLocation();
        if (latest != null) {
            String worldId = latest.get(noticeWorldKey, PersistentDataType.STRING);
            int[] xyz = latest.get(noticeCoordinatesKey, PersistentDataType.INTEGER_ARRAY);
            World world = worldId == null ? null : plugin.getServer().getWorld(UUID.fromString(worldId));
            location = world == null || xyz == null || xyz.length != 3
                    ? null : new Location(world, xyz[0], xyz[1], xyz[2]);
        }

        if (location == null || !location.isWorldLoaded()) {
            player.sendMessage(Component.text("You have no available gravestone."));
            return;
        }

        Location target = location.toBlockLocation();
        target.getWorld().getChunkAtAsync(target, false).thenAccept(chunk -> {
            if (!player.isOnline()) return;
            Skull skull = chunk == null ? null : graveAt(target.getBlock());
            if (skull == null || !player.getUniqueId().toString().equals(
                    skull.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING))) {
                player.sendMessage(Component.text("You have no available gravestone."));
                return;
            }
            target.add(0.5, 0.5, 0.5);
            target.setYaw(player.getLocation().getYaw());
            target.setPitch(player.getLocation().getPitch());
            if (!target.getWorld().getWorldBorder().isInside(target)
                    || !target.getBlock().getRelative(0, 1, 0).isPassable()
                    || !player.teleport(target)) {
                player.sendMessage(Component.text("Your gravestone could not be reached."));
            }
        }).exceptionally(failure -> {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) player.sendMessage(Component.text("Your gravestone could not be reached."));
            });
            return null;
        });
    }

    private Skull graveAt(Block block) {
        if (block.getType() == Material.PLAYER_HEAD && block.getState() instanceof Skull skull
                && skull.getPersistentDataContainer().has(ownerKey, PersistentDataType.STRING)) {
            return skull;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (graveAt(event.getBlock()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> graveAt(block) != null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> graveAt(block) != null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (graveAt(event.getBlock()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluidFlow(BlockFromToEvent event) {
        if (graveAt(event.getToBlock()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDestroy(BlockDestroyEvent event) {
        if (graveAt(event.getBlock()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (event.getBlocks().stream().anyMatch(block -> graveAt(block) != null)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (event.getBlocks().stream().anyMatch(block -> graveAt(block) != null)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickBlock(PlayerPickBlockEvent event) {
        if (graveAt(event.getBlock()) != null) event.setCancelled(true);
    }

    private static Block nearestAir(Location death) {
        World world = death.getWorld();
        int x = death.getBlockX();
        int y = Math.clamp(death.getBlockY(), world.getMinHeight(), world.getMaxHeight() - 1);
        int z = death.getBlockZ();
        if (insideBorder(world, x, y, z) && world.isChunkLoaded(x >> 4, z >> 4)) {
            Block origin = world.getBlockAt(x, y, z);
            if (origin.isEmpty()) return origin;
        }

        Block closest = null;
        long bestDistance = Long.MAX_VALUE;
        Chunk[] chunks = world.getLoadedChunks();
        Arrays.sort(chunks, Comparator.comparingLong(chunk -> chunkDistance(chunk, x, z)));
        for (Chunk chunk : chunks) {
            if (chunkDistance(chunk, x, z) >= bestDistance) break;
            for (int localX = 0; localX < 16; localX++) {
                int blockX = (chunk.getX() << 4) + localX;
                for (int localZ = 0; localZ < 16; localZ++) {
                    int blockZ = (chunk.getZ() << 4) + localZ;
                    long horizontal = square(blockX - x) + square(blockZ - z);
                    if (horizontal >= bestDistance || !insideBorder(world, blockX, y, blockZ)) continue;
                    Block air = nearestInColumn(world, blockX, y, blockZ, bestDistance - horizontal);
                    if (air != null) {
                        closest = air;
                        bestDistance = horizontal + square(air.getY() - y);
                    }
                }
            }
        }
        return closest;
    }

    private static Block nearestInColumn(World world, int x, int y, int z, long distanceLimit) {
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        for (int offset = 0; square(offset) < distanceLimit; offset++) {
            int above = y + offset;
            int below = y - offset;
            if (above >= maxY && below < minY) break;
            if (above < maxY && world.getBlockAt(x, above, z).isEmpty()) {
                return world.getBlockAt(x, above, z);
            }
            if (offset > 0 && below >= minY && world.getBlockAt(x, below, z).isEmpty()) {
                return world.getBlockAt(x, below, z);
            }
        }
        return null;
    }

    private static boolean insideBorder(World world, int x, int y, int z) {
        return world.getWorldBorder().isInside(new Location(world, x + 0.5, y + 0.5, z + 0.5));
    }

    private static long chunkDistance(Chunk chunk, int x, int z) {
        int minX = chunk.getX() << 4;
        int minZ = chunk.getZ() << 4;
        return square(x - Math.clamp(x, minX, minX + 15))
                + square(z - Math.clamp(z, minZ, minZ + 15));
    }

    private static long square(long distance) {
        return distance * distance;
    }
}
