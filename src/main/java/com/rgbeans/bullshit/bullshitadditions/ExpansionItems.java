package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Furnace;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ExpansionItems implements Listener {
    static final int GREEN_MATTER_TIER = 9;
    private static final String[] TIERS = {"basic", "black", "red", "magenta", "pink", "purple", "violet", "blue",
            "cyan", "green", "lime", "yellow", "orange", "white", "fading", "final"};
    private static final int[] COLORS = {0xA3A3A3, 0x23212C, 0xB82432, 0xCF3293, 0xE894AB, 0x792AAF,
            0x9261DE, 0x396DDD, 0x22B6BE, 0x31884B, 0x82C333, 0xF4D743, 0xF69528, 0xEEEEEE, 0x74828F, 0xE6BEFF};
    private static final Map<NamespacedKey, Spec> ITEMS = new HashMap<>();
    private static final NamespacedKey BLOCK_ITEM = AlchemyItems.key("expansion_block");
    private static final NamespacedKey OWNER = AlchemyItems.key("flower_owner");
    private static final NamespacedKey FUEL_OWNER = AlchemyItems.key("infinite_fuel_owner");
    private static final NamespacedKey FUEL_RESERVE = AlchemyItems.key("fuel_ticks_remaining");
    private static final int BURN_CHUNK = Short.MAX_VALUE;

    private static final Spec PHILOSOPHER_STONE = new Spec(AlchemyItems.key("philosophers_stone"),
            "Philosopher’s Stone", Material.MAGMA_CREAM, Use.STONE, 0, 0);

    static ItemStack philosopherStone() {
        return PHILOSOPHER_STONE.create();
    }

    static boolean isPhilosopherStone(ItemStack item) {
        return item != null && item.getType() == PHILOSOPHER_STONE.material
                && item.getPersistentDataContainer().has(PHILOSOPHER_STONE.key, PersistentDataType.BOOLEAN);
    }

    private enum Use { MATERIAL, BLOCK, FUEL, FUEL_BLOCK, COMPONENT, FLOWER, ARMOR, STONE, INFINITE_FUEL }

    private record Spec(NamespacedKey key, String name, Material material, Use use, int tier, long burnTicks) {
        ItemStack create() {
            ItemStack item = new ItemStack(material);
            item.editMeta(meta -> {
                meta.displayName(Component.text(name, NamedTextColor.AQUA));
                meta.getPersistentDataContainer().set(key, PersistentDataType.BOOLEAN, true);
                AlchemyItems.skin(meta, key.getKey());
                if (use == Use.COMPONENT) {
                    meta.lore(java.util.List.of(Component.text("Crafting ingredient", NamedTextColor.GRAY)));
                } else if (use == Use.FLOWER) {
                    meta.lore(java.util.List.of(Component.text(EMCEngine.formatEmc(flowerRate(tier))
                            + " EMC per second while loaded", NamedTextColor.GRAY)));
                } else if (use == Use.ARMOR && meta instanceof LeatherArmorMeta leather) {
                    applyArmor(leather, material, tier);
                } else if (use == Use.INFINITE_FUEL) {
                    meta.lore(java.util.List.of(Component.text("Right-click to bind to your EMC balance", NamedTextColor.GRAY),
                            Component.text("128 EMC per 1,600 ticks of furnace burn time", NamedTextColor.GRAY)));
                    meta.setMaxStackSize(1);
                } else if (use == Use.STONE) {
                    meta.lore(java.util.List.of(Component.text("Right-click to open a crafting grid", NamedTextColor.GRAY),
                            Component.text("Use on stone, dirt, or sand to transmute", NamedTextColor.GRAY)));
                    meta.setMaxStackSize(1);
                }
            });
            return item;
        }

        boolean placeable() {
            return use == Use.BLOCK || use == Use.FUEL_BLOCK || use == Use.FLOWER;
        }
    }

    private final JavaPlugin plugin;
    private final PlayerDataManager data;
    private final Set<Location> flowers = new HashSet<>();
    private final Set<Location> fueledFurnaces = new HashSet<>();
    private final Set<UUID> changedBalances = new HashSet<>();
    ExpansionItems(JavaPlugin plugin, PlayerDataManager data) {
        this.plugin = plugin;
        this.data = data;
    }

    private static Spec item(String id, String name, Material material, Use use, int tier, long burnTicks) {
        Spec spec = new Spec(AlchemyItems.key(id), name, material, use, tier, burnTicks);
        ITEMS.put(spec.key, spec);
        return spec;
    }

    static Spec find(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        for (var key : item.getPersistentDataContainer().getKeys()) {
            Spec spec = ITEMS.get(key);
            if (spec != null && item.getType() == spec.material) return spec;
        }
        return null;
    }

    static void registerRecipes() {
        ITEMS.clear();
        ITEMS.put(PHILOSOPHER_STONE.key, PHILOSOPHER_STONE);
        shaped(PHILOSOPHER_STONE, new String[]{"RGR", "GDG", "RGR"},
                Map.of('R', Material.REDSTONE, 'G', Material.GLOWSTONE_DUST, 'D', Material.DIAMOND));

        Spec infinite = item("infinite_fuel", "Infinite Fuel", Material.COAL, Use.INFINITE_FUEL, 0, 0);
        shaped(infinite, new String[]{"CCC", "CTC", "CCC"},
                Map.of('C', Material.COAL, 'T', new RecipeChoice.ExactChoice(TransmutationTablet.createItem())));

        pack("alchemical_coal_block", "Alchemical Coal Block", AlchemyItems.Item.COAL, 9, Use.FUEL_BLOCK, 57_600);
        pack("mobius_fuel_block", "Mobius Fuel Block", AlchemyItems.Item.MOBIUS, 9, Use.FUEL_BLOCK, 230_400);
        var aeternalisBlock = pack("aeternalis_fuel_block", "Aeternalis Fuel Block", AlchemyItems.Item.AETERNALIS,
                9, Use.FUEL_BLOCK, 921_600);

        Object[] fuels = new Object[TIERS.length];
        Object[] matters = new Object[TIERS.length];
        matters[1] = BlackMatter.recipeChoice();
        fuels[2] = AlchemyItems.Item.AETERNALIS;
        for (int tier = 3; tier <= 13; tier++) {
            long ticks = 102_400L << (2 * (tier - 2));
            Spec fuel = item(TIERS[tier] + "_fuel", title(tier) + " Fuel", Material.COAL, Use.FUEL, tier, ticks);
            FuelCrafting.register(fuel.key, fuel.name, fuel.create(), icon(fuels[tier - 1]));
            fuels[tier] = fuel;
            pack(TIERS[tier] + "_fuel_block", title(tier) + " Fuel Block", fuel, 9, Use.FUEL_BLOCK,
                    ticks * 9);
        }

        pack("black_matter_block", "Black Matter Block", matters[1], 4, Use.BLOCK, 0);
        Spec red = item("red_matter", "Red Matter", Material.CLAY_BALL, Use.MATERIAL, 2, 0);
        shaped(red, new String[]{"AAA", "BBB", "AAA"}, Map.of('A', AlchemyItems.Item.AETERNALIS, 'B', matters[1]));
        matters[2] = red;
        pack("red_matter_block", "Red Matter Block", red, 4, Use.BLOCK, 0);
        for (int tier = 3; tier <= 14; tier++) {
            Spec matter = item(TIERS[tier] + "_matter", title(tier) + " Matter", Material.CLAY_BALL, Use.MATERIAL, tier, 0);
            shaped(matter, new String[]{"FMF", "FMF", "FMF"}, Map.of('F', fuels[tier - 1], 'M', matters[tier - 1]));
            matters[tier] = matter;
            pack(TIERS[tier] + "_matter_block", title(tier) + " Matter Block", matter, 4, Use.BLOCK, 0);
        }
        Spec shard = item("final_star_shard", "Final Star Shard", Material.NETHER_STAR, Use.MATERIAL, 15, 0);
        shaped(shard, new String[]{"SSS", "SNS", "SSS"}, Map.of('S', AlchemyItems.Item.COLOSSAL_OMEGA, 'N', Material.NETHER_STAR));
        matters[15] = shard;

        Spec collector = component("basic_collector", "Basic Collector", 0);
        shaped(collector, new String[]{"GSG", "GAG", "GFG"}, Map.of('G', Material.GLOWSTONE, 'S', Material.GLASS,
                'A', aeternalisBlock, 'F', Material.FURNACE));
        Spec relay = component("basic_relay", "Basic Relay", 0);
        shaped(relay, new String[]{"OSO", "OAO", "OOO"}, Map.of('O', Material.OBSIDIAN, 'S', Material.GLASS, 'A', aeternalisBlock));
        for (int tier = 0; tier < TIERS.length; tier++) {
            if (tier > 0) {
                Spec nextCollector = component(TIERS[tier] + "_collector", title(tier) + " Collector", tier);
                Spec nextRelay = component(TIERS[tier] + "_relay", title(tier) + " Relay", tier);
                shapeless(nextCollector, collector, matters[tier]);
                shapeless(nextRelay, relay, matters[tier]);
                collector = nextCollector;
                relay = nextRelay;
            }
            Spec compressed = component(TIERS[tier] + "_compressed_collector", title(tier) + " Compressed Collector", tier);
            shaped(compressed, new String[]{"CCC", "CCC", "CCC"}, Map.of('C', collector));
            Spec flower = item(TIERS[tier] + "_power_flower", title(tier) + " Power Flower",
                    Material.BARREL, Use.FLOWER, tier, 0);
            shaped(flower, new String[]{"CLC", "RRR", "RRR"},
                    Map.of('C', compressed, 'L', AlchemyItems.Item.LINK, 'R', relay));
        }
        armor(1, matters[1]);
        armor(2, matters[2]);
        armor(GREEN_MATTER_TIER, matters[GREEN_MATTER_TIER]);
    }

    private static Spec component(String id, String name, int tier) {
        return item(id, name, Material.PRISMARINE_SHARD, Use.COMPONENT, tier, 0);
    }

    private static String title(int tier) {
        String name = TIERS[tier];
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static void armor(int tier, Object matter) {
        for (String piece : java.util.List.of("helmet", "chestplate", "leggings", "boots")) {
            String suffix = piece.toUpperCase(Locale.ROOT);
            Spec armor = item(TIERS[tier] + "_matter_" + piece, title(tier) + " Matter " + Character.toUpperCase(piece.charAt(0))
                    + piece.substring(1), Material.valueOf("LEATHER_" + suffix), Use.ARMOR, tier, 0);
            shaped(armor, new String[]{"M M", " N ", "M M"}, Map.of('M', matter, 'N', Material.valueOf("NETHERITE_" + suffix)));
        }
    }

    private static Spec pack(String id, String name, Object input, int count, Use use, long ticks) {
        Spec packed = item(id, name, Material.BARREL, use, 0, ticks);
        Object[] group = new Object[count];
        java.util.Arrays.fill(group, input);
        shapeless(packed, group);
        var unpack = new ShapelessRecipe(AlchemyItems.key(id + "_unpack"), icon(input).asQuantity(count));
        unpack.addIngredient(choice(packed));
        Bukkit.addRecipe(unpack);
        return packed;
    }

    private static RecipeChoice.ExactChoice choice(Object ingredient) {
        return ingredient instanceof RecipeChoice.ExactChoice exact ? exact : new RecipeChoice.ExactChoice(icon(ingredient));
    }

    private static ItemStack icon(Object ingredient) {
        if (ingredient instanceof Spec spec) return spec.create();
        if (ingredient instanceof AlchemyItems.Item item) return item.create();
        if (ingredient instanceof RecipeChoice.ExactChoice exact) return exact.getChoices().getFirst();
        return new ItemStack((Material) ingredient);
    }

    private static void shaped(Spec result, String[] rows, Map<Character, Object> inputs) {
        Map<Character, Object> choices = new HashMap<>();
        inputs.forEach((k, ingredient) -> choices.put(k, ingredient instanceof Material ? ingredient : choice(ingredient)));
        AlchemyItems.shaped(result.key, result.name, result.create(), rows, choices);
    }

    private static void shapeless(Spec result, Object... ingredients) {
        var recipe = new ShapelessRecipe(result.key, result.create());
        var icons = new ArrayList<ItemStack>();
        for (Object ingredient : ingredients) {
            if (ingredient instanceof Material material) recipe.addIngredient(material);
            else recipe.addIngredient(choice(ingredient));
            icons.add(icon(ingredient));
        }
        Bukkit.addRecipe(recipe);
        RecipeRegistry.register(new RecipeInfo(result.name, result.create(), icons.toArray(new ItemStack[9])));
    }

    private static void applyArmor(LeatherArmorMeta meta, Material material, int tier) {
        meta.setColor(Color.fromRGB(COLORS[tier]));
        EquipmentSlotGroup slot;
        int armor;
        switch (material) {
            case LEATHER_HELMET -> { slot = EquipmentSlotGroup.HEAD; armor = 3; }
            case LEATHER_CHESTPLATE -> { slot = EquipmentSlotGroup.CHEST; armor = 8; }
            case LEATHER_LEGGINGS -> { slot = EquipmentSlotGroup.LEGS; armor = 6; }
            default -> { slot = EquipmentSlotGroup.FEET; armor = 3; }
        }
        int bonus = switch (tier) {
            case GREEN_MATTER_TIER -> 2;
            case 2 -> 1;
            default -> 0;
        };
        attribute(meta, Attribute.ARMOR, "armor", armor + bonus, slot);
        attribute(meta, Attribute.ARMOR_TOUGHNESS, "toughness", 3 + bonus, slot);
        attribute(meta, Attribute.KNOCKBACK_RESISTANCE, "knockback", (10 + 5 * bonus) / 100.0, slot);
        MatterArmor.applyPerks(meta, material, tier);
    }

    private static void attribute(LeatherArmorMeta meta, Attribute attribute, String name, double amount, EquipmentSlotGroup slot) {
        meta.addAttributeModifier(attribute, new AttributeModifier(AlchemyItems.key("matter_" + name + "_" + slot),
                amount, AttributeModifier.Operation.ADD_NUMBER, slot));
    }

    static int armorTier(ItemStack item) {
        if (item == null) return 0;
        switch (item.getType()) {
            case LEATHER_HELMET, LEATHER_CHESTPLATE, LEATHER_LEGGINGS, LEATHER_BOOTS -> { }
            default -> { return 0; }
        }
        Spec spec = find(item);
        return spec != null && spec.use == Use.ARMOR ? spec.tier : 0;
    }

    @EventHandler(ignoreCancelled = true)
    public void onPrepareEnchant(PrepareItemEnchantEvent event) {
        if (armorTier(event.getItem()) > 0) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        if (armorTier(event.getItem()) > 0) event.setCancelled(true);
    }

    @EventHandler
    public void onAnvil(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();
        if (armorTier(result) > 0 && !result.getEnchantments().isEmpty()) event.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFuel(FurnaceBurnEvent event) {
        if (!event.isBurning() || !(event.getBlock().getState() instanceof Furnace furnace)) return;
        long remaining = fuelReserve(furnace);
        if (remaining > 0) {
            int duration = (int) Math.min(remaining, BURN_CHUNK);
            if (storeFuelReserve(furnace, remaining - duration)) {
                event.setBurnTime(duration);
                event.setConsumeFuel(false);
            }
            return;
        }
        Spec spec = find(event.getFuel());
        if (spec != null && spec.use == Use.INFINITE_FUEL) {
            burnInfiniteFuel(event);
            return;
        }
        AlchemyItems.Item oldFuel = AlchemyItems.identify(event.getFuel());
        long duration = spec != null ? spec.burnTicks : oldFuel == null ? 0 : oldFuel.burnTicks;
        if (duration <= 0) {
            if (spec != null) event.setCancelled(true);
            return;
        }
        int first = (int) Math.min(duration, BURN_CHUNK);
        if (duration <= BURN_CHUNK || event.willConsumeFuel() && storeFuelReserve(furnace, duration - first)) {
            event.setBurnTime(first);
        }
    }

    private void burnInfiniteFuel(FurnaceBurnEvent event) {
        String account = event.getFuel().getPersistentDataContainer().get(FUEL_OWNER, PersistentDataType.STRING);
        if (account == null) {
            event.setCancelled(true);
            return;
        }
        UUID owner = UUID.fromString(account);
        if (!data.get(owner).spendEmc(128L)) {
            event.setCancelled(true);
            return;
        }
        changedBalances.add(owner);
        event.setBurnTime(1600);
        event.setConsumeFuel(false);
    }

    private static long fuelReserve(Furnace furnace) {
        return furnace.getPersistentDataContainer().getOrDefault(FUEL_RESERVE, PersistentDataType.LONG, 0L);
    }

    private boolean storeFuelReserve(Furnace furnace, long remaining) {
        var pdc = furnace.getPersistentDataContainer();
        if (remaining <= 0) pdc.remove(FUEL_RESERVE);
        else pdc.set(FUEL_RESERVE, PersistentDataType.LONG, remaining);
        if (!furnace.update(false, false)) return false;
        if (remaining > 0) fueledFurnaces.add(furnace.getLocation());
        return true;
    }

    private boolean continueBurning(Location location) {
        if (!loaded(location) || !(location.getBlock().getState() instanceof Furnace furnace)) return true;
        long reserve = fuelReserve(furnace);
        if (reserve <= 0) return true;
        short left = furnace.getBurnTime();
        if (left > 60) return false;
        int duration = (int) Math.min(reserve, BURN_CHUNK - Math.max(0, left));
        furnace.setBurnTime((short) (Math.max(0, left) + duration));
        // The location is already tracked, so the helper only adds an existing entry.
        return storeFuelReserve(furnace, reserve - duration) && reserve == duration;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onStone(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()) return;
        Spec spec = find(event.getItem());
        if (spec == null) return;
        if (spec.use == Use.INFINITE_FUEL) {
            if (event.getClickedBlock() != null && !event.getPlayer().isSneaking()) return;
            event.setCancelled(true);
            ItemStack fuel = event.getItem();
            fuel.editMeta(meta -> meta.getPersistentDataContainer().set(
                    FUEL_OWNER, PersistentDataType.STRING, event.getPlayer().getUniqueId().toString()));
            event.getPlayer().getInventory().setItemInMainHand(fuel);
            event.getPlayer().sendActionBar(Component.text("Infinite Fuel linked to your EMC balance.", NamedTextColor.AQUA));
            return;
        }
        if (spec.use != Use.STONE) return;
        Block block = event.getClickedBlock();
        if (block != null && event.useInteractedBlock() == Event.Result.DENY
                || event.getPlayer().getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
        if (block == null || event.getPlayer().isSneaking()) {
            event.setCancelled(true);
            event.getPlayer().openWorkbench(null, true);
            return;
        }
        if (event.getPlayer().getGameMode() == org.bukkit.GameMode.ADVENTURE) return;
        Material replacement = switch (block.getType()) {
            case STONE -> Material.COBBLESTONE;
            case COBBLESTONE -> Material.STONE;
            case DIRT -> Material.SAND;
            case SAND -> Material.DIRT;
            case GRASS_BLOCK -> Material.SAND;
            default -> null;
        };
        if (replacement == null) return;
        event.setCancelled(true);
        BlockState before = block.getState();
        var breaking = new org.bukkit.event.block.BlockBreakEvent(block, event.getPlayer());
        breaking.setDropItems(false);
        breaking.setExpToDrop(0);
        if (!breaking.callEvent() || !block.getBlockData().equals(before.getBlockData())) return;
        block.setType(replacement, false);
        BlockPlaceEvent placing = new BlockPlaceEvent(block, before, block, new ItemStack(replacement),
                event.getPlayer(), true, EquipmentSlot.HAND);
        boolean placed = placing.callEvent() && placing.canBuild();
        before.update(true, false);
        if (placed) block.setType(replacement, true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Spec spec = find(event.getItemInHand());
        if (spec == null || !spec.placeable() || !(event.getBlock().getState() instanceof Barrel barrel)) return;
        barrel.getPersistentDataContainer().set(BLOCK_ITEM, PersistentDataType.STRING, spec.key.getKey());
        if (spec.use == Use.FLOWER) barrel.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING,
                event.getPlayer().getUniqueId().toString());
        barrel.customName(Component.text(spec.name));
        if (barrel.update(false, false) && spec.use == Use.FLOWER) flowers.add(barrel.getLocation());
    }

    private static Spec blockSpec(BlockState state) {
        if (!(state instanceof Barrel barrel)) return null;
        String id = barrel.getPersistentDataContainer().get(BLOCK_ITEM, PersistentDataType.STRING);
        return id == null ? null : ITEMS.get(AlchemyItems.key(id));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        Spec spec = blockSpec(event.getBlockState());
        if (spec == null) return;
        for (var drop : event.getItems()) {
            if (drop.getItemStack().getType() == Material.BARREL) {
                drop.setItemStack(spec.create());
                break;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (event.getInventory().getHolder(false) instanceof Barrel barrel && blockSpec(barrel) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent event) {
        if (event.getDestination().getHolder(false) instanceof Barrel barrel && blockSpec(barrel) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(BlockExplodeEvent event) {
        event.blockList().removeIf(ExpansionItems::isMarkedBarrel);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent event) {
        event.blockList().removeIf(ExpansionItems::isMarkedBarrel);
    }

    private static boolean isMarkedBarrel(Block block) {
        return block.getType() == Material.BARREL && blockSpec(block.getState(false)) != null;
    }

    void start() {
        for (var world : Bukkit.getWorlds()) for (var chunk : world.getLoadedChunks()) scan(chunk);
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            flowers.removeIf(this::credit);
            fueledFurnaces.removeIf(this::continueBurning);
        }, 20, 20);
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            changedBalances.forEach(data::save);
            changedBalances.clear();
        }, 200, 200);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var inventory = event.getPlayer().getInventory();
        for (int i = 0; i < inventory.getSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (BlackMatter.rename(stack)) inventory.setItem(i, stack);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        ItemStack stack = event.getItem().getItemStack();
        if (BlackMatter.rename(stack)) event.getItem().setItemStack(stack);
    }

    @EventHandler
    public void onLoad(ChunkLoadEvent event) {
        scan(event.getChunk());
    }

    private void scan(Chunk chunk) {
        for (BlockState state : chunk.getTileEntities()) {
            Spec spec = blockSpec(state);
            if (spec != null && spec.use == Use.FLOWER) flowers.add(state.getLocation());
            if (state instanceof Furnace furnace && fuelReserve(furnace) > 0) fueledFurnaces.add(state.getLocation());
        }
    }

    private static boolean loaded(Location location) {
        return location.isWorldLoaded() && location.getWorld().isChunkLoaded(location.getBlockX() >> 4,
                location.getBlockZ() >> 4);
    }

    private boolean credit(Location location) {
        if (!loaded(location)) return true;
        if (!(location.getBlock().getState(false) instanceof Barrel barrel)) return true;
        Spec spec = blockSpec(barrel);
        if (spec == null || spec.use != Use.FLOWER) return true;
        String owner = barrel.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING);
        if (owner != null) {
            UUID account = UUID.fromString(owner);
            data.get(account).addEmc(flowerRate(spec.tier));
            changedBalances.add(account);
        }
        return false;
    }

    static long flowerRate(int tier) {
        long rate = 102;
        for (int i = 0; i < tier; i++) rate *= 6;
        return rate;
    }
}
