package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class AlchemyItems implements Listener {
    private static final NamespacedKey CHARGE = key("star_charge");

    enum Item {
        COAL("alchemical_coal", "Alchemical Coal", Material.COAL, 6_400, 0),
        MOBIUS("mobius_fuel", "Mobius Fuel", Material.COAL, 25_600, 0),
        AETERNALIS("aeternalis_fuel", "Aeternalis Fuel", Material.COAL, 102_400, 0),
        LOW("low_covalence_dust", "Low Covalence Dust", Material.GUNPOWDER, 0, 0),
        MEDIUM("medium_covalence_dust", "Medium Covalence Dust", Material.GLOWSTONE_DUST, 0, 0),
        HIGH("high_covalence_dust", "High Covalence Dust", Material.REDSTONE, 0, 0),
        EIN("klein_star_ein", "Klein Star Ein", Material.AMETHYST_SHARD, 0, 50_000),
        ZWEI("klein_star_zwei", "Klein Star Zwei", Material.AMETHYST_SHARD, 0, 200_000),
        DREI("klein_star_drei", "Klein Star Drei", Material.AMETHYST_SHARD, 0, 800_000),
        VIER("klein_star_vier", "Klein Star Vier", Material.AMETHYST_SHARD, 0, 3_200_000),
        SPHERE("klein_star_sphere", "Klein Star Sphere", Material.AMETHYST_SHARD, 0, 12_800_000),
        OMEGA("klein_star_omega", "Klein Star Omega", Material.AMETHYST_SHARD, 0, 51_200_000),
        MAGNUM_EIN("magnum_star_ein", "Magnum Star Ein", Material.AMETHYST_SHARD, 0, 204_800_000L),
        MAGNUM_ZWEI("magnum_star_zwei", "Magnum Star Zwei", Material.AMETHYST_SHARD, 0, 819_200_000L),
        MAGNUM_DREI("magnum_star_drei", "Magnum Star Drei", Material.AMETHYST_SHARD, 0, 3_276_800_000L),
        MAGNUM_VIER("magnum_star_vier", "Magnum Star Vier", Material.AMETHYST_SHARD, 0, 13_107_200_000L),
        MAGNUM_SPHERE("magnum_star_sphere", "Magnum Star Sphere", Material.AMETHYST_SHARD, 0, 52_428_800_000L),
        MAGNUM_OMEGA("magnum_star_omega", "Magnum Star Omega", Material.AMETHYST_SHARD, 0, 209_715_200_000L),
        COLOSSAL_EIN("colossal_star_ein", "Colossal Star Ein", Material.AMETHYST_SHARD, 0, 838_860_800_000L),
        COLOSSAL_ZWEI("colossal_star_zwei", "Colossal Star Zwei", Material.AMETHYST_SHARD, 0, 3_355_443_200_000L),
        COLOSSAL_DREI("colossal_star_drei", "Colossal Star Drei", Material.AMETHYST_SHARD, 0, 13_421_772_800_000L),
        COLOSSAL_VIER("colossal_star_vier", "Colossal Star Vier", Material.AMETHYST_SHARD, 0, 53_687_091_200_000L),
        COLOSSAL_SPHERE("colossal_star_sphere", "Colossal Star Sphere", Material.AMETHYST_SHARD, 0, 214_748_364_800_000L),
        COLOSSAL_OMEGA("colossal_star_omega", "Colossal Star Omega", Material.AMETHYST_SHARD, 0, 858_993_459_200_000L),
        GARGANTUAN_EIN("gargantuan_star_ein", "Gargantuan Star Ein", Material.AMETHYST_SHARD, 0, 3_435_973_836_800_000L),
        GARGANTUAN_ZWEI("gargantuan_star_zwei", "Gargantuan Star Zwei", Material.AMETHYST_SHARD, 0, 13_743_895_347_200_000L),
        GARGANTUAN_DREI("gargantuan_star_drei", "Gargantuan Star Drei", Material.AMETHYST_SHARD, 0, 54_975_581_388_800_000L),
        GARGANTUAN_VIER("gargantuan_star_vier", "Gargantuan Star Vier", Material.AMETHYST_SHARD, 0, 219_902_325_555_200_000L),
        GARGANTUAN_SPHERE("gargantuan_star_sphere", "Gargantuan Star Sphere", Material.AMETHYST_SHARD, 0, 879_609_302_220_800_000L),
        GARGANTUAN_OMEGA("gargantuan_star_omega", "Gargantuan Star Omega", Material.AMETHYST_SHARD, 0, 3_518_437_208_883_200_000L),
        LINK("personal_emc_link", "Personal EMC Link", Material.BARREL, 0, 0),
        CHEST("alchemical_chest", "Alchemical Chest", Material.BARREL, 0, 0),
        POUCH("alchemical_pouch", "Alchemical Pouch", Material.RABBIT_HIDE, 0, 0);

        private static final Item[] ALL = values();

        final NamespacedKey key;
        final String title;
        final Material material;
        final int burnTicks;
        final long capacity;

        Item(String id, String title, Material material, int burnTicks, long capacity) {
            this.key = key(id);
            this.title = title;
            this.material = material;
            this.burnTicks = burnTicks;
            this.capacity = capacity;
        }

        ItemStack create() {
            ItemStack stack = new ItemStack(material);
            stack.editMeta(meta -> {
                meta.displayName(Component.text(title, NamedTextColor.AQUA));
                meta.getPersistentDataContainer().set(key, PersistentDataType.BOOLEAN, true);
                skin(meta, key.getKey());
                if (capacity > 0 || this == CHEST || this == POUCH) meta.setMaxStackSize(1);
                if (this == LINK) {
                    meta.setEnchantmentGlintOverride(true);
                    meta.lore(List.of(Component.text("Imports items into the placer’s EMC balance", NamedTextColor.GRAY),
                            Component.text("Sneak + right-click with a sample to configure output", NamedTextColor.GRAY)));
                }
                if (burnTicks > 0) meta.lore(List.of(Component.text("Smelts " + burnTicks / 200 + " items", NamedTextColor.GRAY)));
                if (repair(this) > 0) meta.lore(List.of(Component.text("Right-click to repair the item in your offhand", NamedTextColor.GRAY)));
            });
            if (capacity > 0) setCharge(stack, this, 0);
            return stack;
        }

        boolean matches(ItemStack stack) {
            return stack != null && stack.getType() == material
                    && stack.getPersistentDataContainer().has(key, PersistentDataType.BOOLEAN);
        }
    }


    static NamespacedKey key(String id) {
        return new NamespacedKey("bullshitadditions", id);
    }

    static void skin(ItemMeta meta, String id) {
        var model = meta.getCustomModelDataComponent();
        model.setStrings(List.of(id));
        meta.setCustomModelDataComponent(model);
    }

    static Item identify(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        for (Item item : Item.ALL) if (item.matches(stack)) return item;
        return null;
    }

    static long charge(ItemStack star, Item tier) {
        var data = star.getPersistentDataContainer();
        long stored = data.has(CHARGE, PersistentDataType.LONG)
                ? data.getOrDefault(CHARGE, PersistentDataType.LONG, 0L)
                : data.getOrDefault(CHARGE, PersistentDataType.INTEGER, 0);
        return Math.clamp(stored, 0, tier.capacity);
    }

    static void setCharge(ItemStack star, Item tier, long value) {
        star.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            // Keep existing Klein Star metadata compatible with exact crafting recipes.
            boolean fitsInt = tier.capacity <= Integer.MAX_VALUE;
            if (fitsInt) data.set(CHARGE, PersistentDataType.INTEGER, (int) value);
            else data.set(CHARGE, PersistentDataType.LONG, value);
            if (meta instanceof Damageable damage) {
                int maximum = fitsInt ? (int) tier.capacity : 1_000_000;
                int remainingDamage = fitsInt ? (int) (tier.capacity - value)
                        : (int) Math.ceil((tier.capacity - value) / (double) tier.capacity * maximum);
                damage.setMaxDamage(maximum);
                damage.setDamage(Math.min(maximum - 1, remainingDamage));
            }
            meta.lore(List.of(Component.text("EMC: " + EMCEngine.formatEmc(value) + " / "
                    + EMCEngine.formatEmc(tier.capacity), NamedTextColor.GRAY)));
        });
    }

    static boolean spendStar(Player player, long cost, boolean debit) {
        if (cost <= 0 || cost > Item.GARGANTUAN_OMEGA.capacity) return false;
        var inventory = player.getInventory();
        ItemStack[] slots = inventory.getStorageContents();
        for (int i = 0; i <= slots.length; i++) {
            ItemStack stack = i == slots.length ? inventory.getItemInOffHand() : slots[i];
            Item tier = identify(stack);
            if (tier == null || tier.capacity == 0 || stack.getAmount() != 1) continue;
            long available = charge(stack, tier);
            if (available < cost) continue;
            if (debit) {
                setCharge(stack, tier, available - cost);
                if (i == slots.length) inventory.setItemInOffHand(stack);
                else inventory.setItem(i, stack);
            }
            return true;
        }
        return false;
    }

    static long value(ItemStack stack) {
        var custom = TransmutationTable.matchTransmutable(stack);
        if (custom != null) return custom.emc();
        if (!stack.getPersistentDataContainer().isEmpty()) return 0;
        var meta = stack.getItemMeta();
        if (meta instanceof org.bukkit.inventory.meta.BundleMeta bundle && bundle.hasItems()
                || meta instanceof org.bukkit.inventory.meta.BlockStateMeta block && block.hasBlockState()
                && block.getBlockState() instanceof org.bukkit.inventory.InventoryHolder container
                && !container.getInventory().isEmpty()) return 0;
        Long value = EMCEngine.get(stack.getType());
        return value == null ? 0 : value;
    }

    static long storedEmc(ItemStack stack) {
        Item star = identify(stack);
        return star == null || star.capacity == 0 ? 0 : charge(stack, star);
    }

    static void registerRecipes() {
        FuelCrafting.register(Item.COAL.key, Item.COAL.title, Item.COAL.create(), new ItemStack(Material.COAL));
        FuelCrafting.register(Item.MOBIUS.key, Item.MOBIUS.title, Item.MOBIUS.create(), Item.COAL.create());
        FuelCrafting.register(Item.AETERNALIS.key, Item.AETERNALIS.title, Item.AETERNALIS.create(), Item.MOBIUS.create());
        shapeless(Item.LOW, 40, Material.COBBLESTONE, 8, Material.CHARCOAL, 1);
        shapeless(Item.MEDIUM, 40, Material.IRON_INGOT, 1, Material.REDSTONE, 1);
        shapeless(Item.HIGH, 40, Material.DIAMOND, 1, Material.COAL, 1);
        shaped(Item.EIN.key, Item.EIN.title, Item.EIN.create(), new String[]{"MMM", "MDM", "MMM"},
                Map.of('M', Item.MOBIUS, 'D', Material.DIAMOND));
        Item previous = Item.EIN;
        for (Item tier : List.of(Item.ZWEI, Item.DREI, Item.VIER, Item.SPHERE, Item.OMEGA,
                Item.MAGNUM_EIN, Item.MAGNUM_ZWEI, Item.MAGNUM_DREI, Item.MAGNUM_VIER, Item.MAGNUM_SPHERE, Item.MAGNUM_OMEGA,
                Item.COLOSSAL_EIN, Item.COLOSSAL_ZWEI, Item.COLOSSAL_DREI, Item.COLOSSAL_VIER,
                Item.COLOSSAL_SPHERE, Item.COLOSSAL_OMEGA,
                Item.GARGANTUAN_EIN, Item.GARGANTUAN_ZWEI, Item.GARGANTUAN_DREI, Item.GARGANTUAN_VIER,
                Item.GARGANTUAN_SPHERE, Item.GARGANTUAN_OMEGA)) {
            shapeless(tier, 1, previous, 4);
            previous = tier;
        }
        shaped(Item.CHEST.key, Item.CHEST.title, Item.CHEST.create(), new String[]{"LMH", "SDS", "ICI"},
                Map.of('L', Item.LOW, 'M', Item.MEDIUM, 'H', Item.HIGH, 'S', Material.STONE, 'D', Material.DIAMOND,
                        'I', Material.IRON_INGOT, 'C', Material.CHEST));
        shaped(Item.POUCH.key, Item.POUCH.title, Item.POUCH.create(), new String[]{"HHH", "WCW", "WWW"},
                Map.of('H', Item.HIGH, 'W', Material.WHITE_WOOL, 'C', Item.CHEST));
    }

    static void shaped(NamespacedKey key, String title, ItemStack result, String[] rows, Map<Character, Object> ingredients) {
        var recipe = new ShapedRecipe(key, result);
        recipe.shape(rows);
        ingredients.forEach((symbol, ingredient) -> recipe.setIngredient(symbol, choice(ingredient)));
        Bukkit.addRecipe(recipe);
        var grid = new ItemStack[9];
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                Object ingredient = ingredients.get(rows[y].charAt(x));
                if (ingredient != null) grid[y * 3 + x] = icon(ingredient);
            }
        }
        RecipeRegistry.register(new RecipeInfo(title, result, grid));
    }

    private static void shapeless(Item result, int count, Object... groups) {
        ItemStack stack = result.create().asQuantity(count);
        var recipe = new ShapelessRecipe(result.key, stack);
        var grid = new ArrayList<ItemStack>();
        for (int i = 0; i < groups.length; i += 2) {
            for (int n = 0; n < (int) groups[i + 1]; n++) {
                recipe.addIngredient(choice(groups[i]));
                grid.add(icon(groups[i]));
            }
        }
        Bukkit.addRecipe(recipe);
        RecipeRegistry.register(new RecipeInfo(result.title, stack, grid.toArray(new ItemStack[9])));
    }

    private static RecipeChoice choice(Object ingredient) {
        if (ingredient instanceof RecipeChoice exact) return exact;
        if (ingredient instanceof Item item) return new RecipeChoice.ExactChoice(item.create());
        return new RecipeChoice.MaterialChoice((Material) ingredient);
    }

    private static ItemStack icon(Object ingredient) {
        if (ingredient instanceof RecipeChoice.ExactChoice exact) return exact.getChoices().getFirst();
        return ingredient instanceof Item item ? item.create() : new ItemStack((Material) ingredient);
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent event) {
        // A carrier material is not an interchangeable vanilla crafting ingredient.
        var result = event.getInventory().getResult();
        if (result == null) return;
        var recipe = event.getRecipe();
        var exact = new ArrayList<ItemStack>();
        if (recipe instanceof ShapedRecipe shaped) collectExact(shaped.getChoiceMap().values(), exact);
        if (recipe instanceof ShapelessRecipe shapeless) collectExact(shapeless.getChoiceList(), exact);
        for (ItemStack input : event.getInventory().getMatrix()) {
            if ((identify(input) != null || ExpansionItems.find(input) != null || BlackMatter.isItem(input)) && exact.stream().noneMatch(input::isSimilar)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    static void collectExact(Iterable<RecipeChoice> choices, List<ItemStack> output) {
        for (RecipeChoice choice : choices) {
            if (choice instanceof RecipeChoice.ExactChoice exact) output.addAll(exact.getChoices());
        }
    }

    @EventHandler
    public void onRepair(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()
                || event.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK
                && event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return;
        ItemStack held = event.getItem();
        int amount = repair(identify(held));
        if (amount == 0) return;
        event.setCancelled(true);
        var inventory = event.getPlayer().getInventory();
        ItemStack tool = inventory.getItemInOffHand();
        if (identify(tool) != null || !(tool.getItemMeta() instanceof Damageable damage)
                || !damage.hasDamage() || damage.getDamage() <= 0) return;
        damage.setDamage(Math.max(0, damage.getDamage() - amount));
        tool.setItemMeta(damage);
        inventory.setItemInOffHand(tool);
        held.setAmount(held.getAmount() - 1);
        inventory.setItemInMainHand(held);
    }

    private static int repair(Item item) {
        if (item == Item.LOW) return 16;
        if (item == Item.MEDIUM) return 128;
        if (item == Item.HIGH) return 512;
        return 0;
    }
}
