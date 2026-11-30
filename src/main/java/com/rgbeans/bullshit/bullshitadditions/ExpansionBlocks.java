package com.rgbeans.bullshit.bullshitadditions;

import com.rgbeans.bullshit.bullshitadditions.ExpansionItems.Spec;
import com.rgbeans.bullshit.bullshitadditions.ExpansionItems.Use;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ExpansionBlocks implements Listener {
    static final String VISUALS_CHANNEL = "bullshitadditions:expansion_visuals";
    private static final NamespacedKey LEGACY_BLOCK = AlchemyItems.key("expansion_block");
    private static final NamespacedKey LEGACY_OWNER = AlchemyItems.key("flower_owner");
    private static final NamespacedKey PLACEMENTS = AlchemyItems.key("expansion_placements");

    private record Placement(Spec spec, UUID owner) {}
    private record ChunkAddress(UUID world, int x, int z) {
        static ChunkAddress of(Chunk chunk) {
            return new ChunkAddress(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        }
    }

    private final JavaPlugin plugin;
    private final PlayerDataManager data;
    private final Map<Location, Placement> flowers = new HashMap<>();
    private final Map<ChunkAddress, Map<Location, ItemDisplay>> displays = new HashMap<>();
    private final Set<UUID> changedBalances = new HashSet<>();

    ExpansionBlocks(JavaPlugin plugin, PlayerDataManager data) {
        this.plugin = plugin;
        this.data = data;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, VISUALS_CHANNEL);
    }

    void start() {
        for (var world : Bukkit.getWorlds()) for (var chunk : world.getLoadedChunks()) scan(chunk);
        Bukkit.getScheduler().runTaskTimer(plugin,
                () -> flowers.entrySet().removeIf(entry -> credit(entry.getKey(), entry.getValue())), 20, 20);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            changedBalances.forEach(data::save);
            changedBalances.clear();
        }, 200, 200);
    }

    void stop() {
        displays.values().forEach(chunk -> chunk.values().forEach(ItemDisplay::remove));
        displays.clear();
        flowers.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!event.canBuild()) return;
        Block block = event.getBlockPlaced();
        Spec spec = ExpansionItems.find(event.getItemInHand());
        if (spec == null || !spec.placeable() || !spec.matchesMaterial(block.getType())) {
            if (isManagedNonTile(block) || flowers.containsKey(block.getLocation())) forget(block);
            return;
        }

        UUID owner = spec.use() == Use.FLOWER ? event.getPlayer().getUniqueId() : null;
        var placement = new Placement(spec, owner);
        if (block.getState() instanceof Barrel barrel) {
            var pdc = barrel.getPersistentDataContainer();
            pdc.set(LEGACY_BLOCK, PersistentDataType.STRING, spec.key().getKey());
            if (owner != null) pdc.set(LEGACY_OWNER, PersistentDataType.STRING, owner.toString());
            barrel.customName(Component.text(spec.name()));
            if (!barrel.update(false, false)) return;
            if (owner != null) Bukkit.getScheduler().runTask(plugin, () -> {
                if (block.getState() instanceof Barrel current) migrateFlower(current, legacy(current));
            });
        } else {
            store(block, placement);
        }
        removeDisplay(block);
        track(block, placement);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (read(block.getState(false)) == null) return;
        Material before = block.getType();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (block.getType() != before && read(block.getState(false)) == null) forget(block);
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        BlockState original = event.getBlockState();
        Placement placement = read(original);
        if (placement == null) return;
        for (var drop : event.getItems()) {
            Material type = drop.getItemStack().getType();
            if (type == original.getType() || placement.spec.use() == Use.SUN && type == Material.GLOWSTONE_DUST) {
                drop.setItemStack(placement.spec.create());
                break;
            }
        }
        forget(event.getBlock());
    }

    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (event.getInventory().getHolder(false) instanceof Barrel barrel && legacy(barrel) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent event) {
        if (event.getDestination().getHolder(false) instanceof Barrel barrel && legacy(barrel) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPotUse(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction().isRightClick() && block != null && block.getType() == Material.FLOWER_POT && isManagedNonTile(block)) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent event) {
        Block block = event.getBlock();
        if (block.getType() == Material.FLOWER_POT && isManagedNonTile(block)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFluid(BlockFromToEvent event) {
        Block target = event.getToBlock();
        if (target.getType() == Material.FLOWER_POT && isManagedNonTile(target)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (protectedBlock(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent event) {
        if (event.getBlocks().stream().anyMatch(ExpansionBlocks::isManagedNonTile)
                || isManagedNonTile(event.getBlock().getRelative(event.getDirection()))) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonRetractEvent event) {
        if (event.getBlocks().stream().anyMatch(ExpansionBlocks::isManagedNonTile)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(BlockExplodeEvent event) {
        event.blockList().removeIf(ExpansionBlocks::protectedBlock);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent event) {
        event.blockList().removeIf(ExpansionBlocks::protectedBlock);
    }

    private static boolean protectedBlock(Block block) {
        return isManagedNonTile(block) || block.getType() == Material.BARREL
                && block.getState(false) instanceof Barrel barrel && legacy(barrel) != null;
    }

    static boolean isManagedNonTile(Block block) {
        Material type = block.getType();
        return (type == Material.FLOWER_POT || type == Material.GLOWSTONE) && stored(block, type) != null;
    }

    @EventHandler
    public void onLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (chunk.isLoaded()) scan(chunk);
        });
    }

    @EventHandler
    public void onUnload(ChunkUnloadEvent event) {
        var removed = displays.remove(ChunkAddress.of(event.getChunk()));
        if (removed == null) return;
        removed.forEach((location, display) -> {
            flowers.remove(location);
            if (display != null) display.remove();
        });
    }

    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent event) {
        if (VISUALS_CHANNEL.equals(event.getChannel())) showModels(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        if (event.getPlayer().getListeningPluginChannels().contains(VISUALS_CHANNEL)) showModels(event.getPlayer());
    }

    private void showModels(Player player) {
        UUID world = player.getWorld().getUID();
        displays.forEach((chunk, models) -> {
            if (world.equals(chunk.world)) models.values().forEach(model -> {
                if (model != null) player.showEntity(plugin, model);
            });
        });
    }

    private void scan(Chunk chunk) {
        for (BlockState state : chunk.getTileEntities()) {
            if (!(state instanceof Barrel barrel)) continue;
            Placement placement = legacy(barrel);
            if (placement == null || migrateFlower(barrel, placement)) continue;
            track(barrel.getBlock(), placement);
        }
        var root = chunk.getPersistentDataContainer().get(PLACEMENTS, PersistentDataType.TAG_CONTAINER);
        if (root == null) return;
        for (NamespacedKey key : root.getKeys()) {
            String[] position = key.getKey().split("_", 3);
            int x = Integer.parseInt(position[0]);
            int y = Integer.parseInt(position[1]);
            int z = Integer.parseInt(position[2]);
            Block block = chunk.getBlock(x, y, z);
            Placement placement = decode(root.get(key, PersistentDataType.STRING));
            if (placement != null && placement.spec.material() == block.getType()) track(block, placement);
            else store(block, null);
        }
    }

    private boolean migrateFlower(Barrel barrel, Placement placement) {
        if (placement == null || placement.spec.use() != Use.FLOWER || !barrel.getSnapshotInventory().isEmpty()) return false;
        Block block = barrel.getBlock();
        var pot = Material.FLOWER_POT.createBlockData();
        if (!pot.isSupported(block)) return false;
        block.setBlockData(pot, false);
        store(block, placement);
        removeDisplay(block);
        track(block, placement);
        return true;
    }

    private void track(Block block, Placement placement) {
        Location location = block.getLocation();
        if (placement.spec.use() == Use.FLOWER) flowers.put(location, placement);
        var chunk = displays.computeIfAbsent(ChunkAddress.of(block.getChunk()), ignored -> new HashMap<>());
        if (chunk.containsKey(location)) return;
        if (block.getType() == Material.BARREL && placement.spec.use() == Use.FLOWER) {
            chunk.put(location, null);
            return;
        }

        ItemDisplay display = block.getWorld().spawn(location.clone().add(0.5, 0.5, 0.5), ItemDisplay.class, model -> {
            var stack = placement.spec.create();
            stack.editMeta(meta -> meta.setEnchantmentGlintOverride(false));
            model.setItemStack(stack);
            model.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            var transform = model.getTransformation();
            transform.getScale().set(1.004f);
            model.setTransformation(transform);
            model.setPersistent(false);
            model.setVisibleByDefault(false);
        });
        chunk.put(location, display);
        for (Player player : block.getWorld().getPlayers()) {
            if (player.getListeningPluginChannels().contains(VISUALS_CHANNEL)) player.showEntity(plugin, display);
        }
    }

    private void forget(Block block) {
        store(block, null);
        flowers.remove(block.getLocation());
        removeDisplay(block);
    }

    private void removeDisplay(Block block) {
        var address = ChunkAddress.of(block.getChunk());
        var chunk = displays.get(address);
        if (chunk == null) return;
        ItemDisplay removed = chunk.remove(block.getLocation());
        if (removed != null) removed.remove();
        if (chunk.isEmpty()) displays.remove(address);
    }

    private boolean credit(Location location, Placement placement) {
        var world = location.getWorld();
        if (world == null || !world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) return true;
        Block block = location.getBlock();
        if (!placement.spec.matchesMaterial(block.getType())
                || block.getType() == Material.BARREL && !placement.equals(read(block.getState(false)))) {
            store(block, null);
            removeDisplay(block);
            return true;
        }
        if (placement.owner == null) return false;
        Block below = block.getRelative(BlockFace.DOWN);
        boolean boosted = below.getType() == Material.GLOWSTONE && isManagedNonTile(below);
        data.get(placement.owner).addEmc(ExpansionItems.flowerRate(placement.spec.tier()) * (boosted ? 10 : 1));
        changedBalances.add(placement.owner);
        return false;
    }

    private static Placement read(BlockState state) {
        if (state instanceof Barrel barrel) return legacy(barrel);
        Material type = state.getType();
        return type == Material.FLOWER_POT || type == Material.GLOWSTONE ? stored(state.getBlock(), type) : null;
    }

    private static Placement legacy(Barrel barrel) {
        var pdc = barrel.getPersistentDataContainer();
        Spec spec = ExpansionItems.byId(pdc.get(LEGACY_BLOCK, PersistentDataType.STRING));
        if (spec == null || !spec.placeable() || !spec.matchesMaterial(Material.BARREL)) return null;
        String owner = pdc.get(LEGACY_OWNER, PersistentDataType.STRING);
        return new Placement(spec, owner == null ? null : UUID.fromString(owner));
    }

    private static Placement stored(Block block, Material expected) {
        var root = block.getChunk().getPersistentDataContainer().get(PLACEMENTS, PersistentDataType.TAG_CONTAINER);
        if (root == null) return null;
        Placement placement = decode(root.get(positionKey(block), PersistentDataType.STRING));
        return placement != null && placement.spec.material() == expected ? placement : null;
    }

    private static Placement decode(String value) {
        if (value == null) return null;
        String[] parts = value.split(" ", 2);
        Spec spec = ExpansionItems.byId(parts[0]);
        if (spec == null || !spec.placeable()) return null;
        return new Placement(spec, parts.length == 2 ? UUID.fromString(parts[1]) : null);
    }

    private static void store(Block block, Placement placement) {
        var pdc = block.getChunk().getPersistentDataContainer();
        var root = pdc.get(PLACEMENTS, PersistentDataType.TAG_CONTAINER);
        if (root == null && placement == null) return;
        if (root == null) root = pdc.getAdapterContext().newPersistentDataContainer();
        var key = positionKey(block);
        if (placement == null) root.remove(key);
        else root.set(key, PersistentDataType.STRING, placement.spec.key().getKey()
                + (placement.owner == null ? "" : " " + placement.owner));
        if (root.isEmpty()) pdc.remove(PLACEMENTS);
        else pdc.set(PLACEMENTS, PersistentDataType.TAG_CONTAINER, root);
    }

    private static NamespacedKey positionKey(Block block) {
        return AlchemyItems.key((block.getX() & 15) + "_" + block.getY() + "_" + (block.getZ() & 15));
    }
}
