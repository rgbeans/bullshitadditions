package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Segmentable;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Candle;
import org.bukkit.block.data.type.FlowerBed;
import org.bukkit.block.data.type.Piston;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.block.data.type.SeaPickle;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Snow;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.block.data.type.TurtleEgg;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class SchematicWand implements Listener {
    static final NamespacedKey KEY = new NamespacedKey("bullshitadditions", "schematic_wand");
    private static final String QUERY = "bullshitadditions:wand_query";
    private static final String TARGET = "bullshitadditions:wand_target";
    private static final double REACH = 4.5;
    private static final long REQUEST_WINDOW_NS = 2_000_000_000L;
    private static final long MIN_INTERVAL_NS = 150_000_000L;
    private static final int HEADER_BYTES = Integer.BYTES * 4;

    private final JavaPlugin plugin;
    private final Map<UUID, Request> requests = new HashMap<>();
    private int sequence;

    private record Request(int id, UUID world, long issued, boolean used) {}

    SchematicWand(JavaPlugin plugin) {
        this.plugin = plugin;
        var messenger = plugin.getServer().getMessenger();
        messenger.registerOutgoingPluginChannel(plugin, QUERY);
        messenger.registerIncomingPluginChannel(plugin, TARGET, (channel, player, data) -> onTarget(player, data));
    }

    static ItemStack createItem() {
        ItemStack item = new ItemStack(Material.BREEZE_ROD);
        item.editMeta(meta -> {
            meta.displayName(Component.text("Schematic Wand", NamedTextColor.AQUA));
            meta.lore(List.of(Component.text("Powered by a charged Klein Star", NamedTextColor.GRAY),
                    Component.text("Right-click with a block in your offhand, or use Litematica", NamedTextColor.GRAY)));
            AlchemyItems.skin(meta, "schematic_wand");
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.BOOLEAN, true);
        });
        return item;
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND && event.getAction().isRightClick()
                && isWand(event.getPlayer().getInventory().getItemInMainHand())) {
            event.setCancelled(true);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick() || !isWand(event.getItem())
                || event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!canBuild(player)) return;
        long now = System.nanoTime();
        Request previous = requests.get(player.getUniqueId());
        if (previous != null && now - previous.issued() < MIN_INTERVAL_NS) return;
        Request request = new Request(++sequence, player.getWorld().getUID(), now, false);
        requests.put(player.getUniqueId(), request);
        if (!hasHelper(player)) {
            placeFromOffhand(player);
            return;
        }
        player.sendPluginMessage(plugin, QUERY, ByteBuffer.allocate(Integer.BYTES).putInt(request.id()).array());
    }

    static boolean hasHelper(Player player) {
        return player.getListeningPluginChannels().contains(QUERY);
    }

    private void placeFromOffhand(Player player) {
        ItemStack sample = player.getInventory().getItemInOffHand();
        if (!sample.getType().isBlock() || sample.getType().isAir() || sample.hasItemMeta()) {
            tell(player, "Hold a vanilla block in your offhand to use as a sample.");
            return;
        }
        var hit = player.rayTraceBlocks(REACH, FluidCollisionMode.NEVER);
        if (hit == null || hit.getHitBlock() == null || hit.getHitBlockFace() == null) return;
        Block target = hit.getHitBlock();
        if (!player.isSneaking()) {
            target = target.getRelative(hit.getHitBlockFace());
            if (!target.isEmpty()) return;
        }
        if (!canEdit(player, target)) return;
        place(player, target, BoundingBox.of(target, target), hit.getHitBlockFace().getOppositeFace(),
                sample.getType().createBlockData());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        requests.remove(event.getPlayer().getUniqueId());
    }

    private void onTarget(Player player, byte[] payload) {
        if (payload.length <= HEADER_BYTES || payload.length > 512 || !canBuild(player)
                || !isWand(player.getInventory().getItemInMainHand())) return;

        ByteBuffer packet = ByteBuffer.wrap(payload);
        int id = packet.getInt();
        UUID uuid = player.getUniqueId();
        Request request = requests.get(uuid);
        if (request == null || request.id() != id || request.used()
                || !request.world().equals(player.getWorld().getUID())
                || System.nanoTime() - request.issued() > REQUEST_WINDOW_NS) return;
        requests.put(uuid, new Request(id, request.world(), request.issued(), true));

        int x = packet.getInt();
        int y = packet.getInt();
        int z = packet.getInt();
        var world = player.getWorld();
        Location eye = player.getEyeLocation();
        BoundingBox cell = new BoundingBox(x, y, z, (double) x + 1, (double) y + 1, (double) z + 1);
        var direction = eye.getDirection();
        var hit = cell.rayTrace(eye.toVector(), direction, REACH);
        if (hit == null || hit.getHitBlockFace() == null || y < world.getMinHeight() || y >= world.getMaxHeight()
                || !world.isChunkLoaded(x >> 4, z >> 4)
                || !world.getWorldBorder().isInside(new Location(world, x + 0.5, y + 0.5, z + 0.5))) return;
        Block target = world.getBlockAt(x, y, z);
        var obstruction = world.rayTraceBlocks(eye, direction, REACH, FluidCollisionMode.NEVER, true);
        if (obstruction != null && !target.equals(obstruction.getHitBlock())
                && obstruction.getHitPosition().distanceSquared(eye.toVector())
                < hit.getHitPosition().distanceSquared(eye.toVector())) return;
        if (!canEdit(player, target)) return;

        BlockData desired;
        try {
            desired = plugin.getServer().createBlockData(
                    new String(payload, HEADER_BYTES, payload.length - HEADER_BYTES, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ignored) {
            return;
        }
        place(player, target, cell, hit.getHitBlockFace(), desired);
    }

    private boolean canEdit(Player player, Block target) {
        var world = player.getWorld();
        if (target.getY() < world.getMinHeight() || target.getY() >= world.getMaxHeight()
                || !world.isChunkLoaded(target.getX() >> 4, target.getZ() >> 4)
                || !world.getWorldBorder().isInside(target.getLocation().add(0.5, 0.5, 0.5))) return false;
        if (player.isOp() || !world.equals(plugin.getServer().getWorlds().getFirst())) return true;
        Location spawn = world.getSpawnLocation();
        int radius = plugin.getServer().getSpawnRadius();
        return radius <= 0 || Math.abs(target.getX() - spawn.getBlockX()) > radius
                || Math.abs(target.getZ() - spawn.getBlockZ()) > radius;
    }

    private void place(Player player, Block target, BoundingBox cell, BlockFace face, BlockData desired) {
        var before = target.getState();
        BlockData existing = before.getBlockData();
        if (existing.equals(desired)) return;
        boolean replacing = !target.isEmpty();
        long placementCost = price(desired);
        long removalCost = replacing ? price(existing) : 0;
        if (desired.getMaterial().isAir() || placementCost <= 0 || replacing && removalCost <= 0
                || before instanceof TileState || desired.createBlockState() instanceof TileState
                || Elevator.isElevator(target)) {
            tell(player, "The wand needs EMC-priced, single blocks without block entities.");
            return;
        }
        if (!desired.isSupported(target.getLocation()) || !target.canPlace(desired)
                || desired.getMaterial().isSolid() && !target.getWorld()
                .getNearbyEntities(cell, entity -> entity instanceof LivingEntity).isEmpty()) return;

        if (placementCost > Long.MAX_VALUE - removalCost) return;
        long cost = placementCost + removalCost;
        if (!AlchemyItems.spendStar(player, cost, false)) {
            tell(player, "You need a Klein Star with at least " + cost + " EMC.");
            return;
        }
        if (replacing) {
            BlockBreakEvent removal = new BlockBreakEvent(target, player);
            removal.setDropItems(false);
            removal.setExpToDrop(0);
            if (!removal.callEvent() || !target.getBlockData().equals(existing)) return;
        }

        target.setBlockData(desired, false);
        try {
            BlockPlaceEvent placement = new BlockPlaceEvent(target, before, target.getRelative(face),
                    new ItemStack(desired.getPlacementMaterial()), player, true, EquipmentSlot.HAND);
            if (!placement.callEvent() || !placement.canBuild() || !target.getBlockData().equals(desired)
                    || !AlchemyItems.spendStar(player, cost, true)) return;
        } finally {
            before.update(true, false);
        }
        target.setBlockData(desired);
        tell(player, "Used " + cost + " EMC.");
    }

    private static long price(BlockData data) {
        Material material = data.getPlacementMaterial();
        if (material.isAir() || !material.isItem() || data.getMaterial().getHardness() < 0
                || data instanceof Bed || data instanceof Bisected && !(data instanceof Stairs || data instanceof TrapDoor)
                || data instanceof Piston piston && piston.isExtended()
                || data.getMaterial() == Material.PISTON_HEAD || data.getMaterial() == Material.MOVING_PISTON) return 0;
        Long value = EMCEngine.get(material);
        if (value == null || value <= 0) return 0;
        int quantity = switch (data) {
            case Slab slab -> slab.getType() == Slab.Type.DOUBLE ? 2 : 1;
            case Candle candle -> candle.getCandles();
            case TurtleEgg egg -> egg.getEggs();
            case SeaPickle pickle -> pickle.getPickles();
            case Snow snow -> snow.getLayers();
            case FlowerBed flowers -> flowers.getFlowerAmount();
            case Segmentable segments -> segments.getSegmentAmount();
            default -> 1;
        };
        if (value > Long.MAX_VALUE / quantity) return 0;
        long total = value * quantity;
        if (data instanceof RespawnAnchor anchor && anchor.getCharges() > 0) {
            Long glowstone = EMCEngine.get(Material.GLOWSTONE);
            if (glowstone == null || glowstone <= 0 || glowstone > (Long.MAX_VALUE - total) / anchor.getCharges()) return 0;
            total += glowstone * anchor.getCharges();
        }
        return total;
    }

    private static boolean isWand(ItemStack item) {
        return item != null && item.getPersistentDataContainer().has(KEY, PersistentDataType.BOOLEAN);
    }

    private static boolean canBuild(Player player) {
        return player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.CREATIVE;
    }

    private static void tell(Player player, String message) {
        player.sendActionBar(Component.text(message, NamedTextColor.AQUA));
    }
}
