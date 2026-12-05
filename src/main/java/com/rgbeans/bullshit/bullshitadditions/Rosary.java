package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

final class Rosary implements Listener {
    private static final NamespacedKey KEY = AlchemyItems.key("rosary");
    private static final NamespacedKey PROTECTED_UNTIL = AlchemyItems.key("rosary_protected_until");
    private static final String OUR_FATHER = "Our Father";
    private static final String HAIL_MARY = "Hail Mary";
    private static final String GLORY_BE = "Glory Be";
    private static final List<String> OPENING = List.of(
            "Apostles’ Creed", OUR_FATHER, HAIL_MARY, HAIL_MARY, HAIL_MARY, GLORY_BE);
    private static final List<String> DECADE = decade();
    private static final List<String> CLOSING = List.of("Hail Holy Queen", "O God, Whose Only Begotten Son");
    private static final int SECTION_COUNT = 7;
    private static final int FIRST_PRAYER_SLOT = 9;
    private static final int GLOW_REFRESH_TICKS = 5;

    private final Bullshitadditions plugin;
    private final Gravestones gravestones;

    Rosary(Bullshitadditions plugin, Gravestones gravestones) {
        this.plugin = plugin;
        this.gravestones = gravestones;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshPrayerGlow, 1, GLOW_REFRESH_TICKS);
    }

    static void registerRecipe(Bullshitadditions plugin) {
        ItemStack item = icon(Material.PRISMARINE_CRYSTALS, "Rosary", NamedTextColor.GOLD,
                "rosary", "Right-click to choose a set of mysteries.");
        item.editMeta(meta -> meta.getPersistentDataContainer().set(KEY, PersistentDataType.BOOLEAN, true));
        Bukkit.addRecipe(new ShapedRecipe(new NamespacedKey(plugin, "rosary"), item)
                .shape("XXX", "X X", " Y ")
                .setIngredient('X', Material.POPPY)
                .setIngredient('Y', Material.GOLD_NUGGET));
    }

    private enum Mysteries {
        LUMINOUS("Luminous", Material.GLOWSTONE_DUST, "Bless nearby players for 3 minutes.",
                "The Baptism in the Jordan", "The Wedding at Cana", "The Proclamation of the Kingdom",
                "The Transfiguration", "The Institution of the Eucharist"),
        GLORIOUS("Glorious", Material.ENDER_PEARL, "Return to your latest gravestone.",
                "The Resurrection", "The Ascension", "The Descent of the Holy Spirit",
                "The Assumption", "The Coronation of Mary"),
        SORROWFUL("Sorrowful", Material.CRYING_OBSIDIAN, "Survive at half a heart or more for 5 minutes.",
                "The Agony in the Garden", "The Scourging at the Pillar", "The Crowning with Thorns",
                "The Carrying of the Cross", "The Crucifixion"),
        JOYFUL("Joyful", Material.GOLDEN_APPLE, "Renew nearby players and grant 10 levels.",
                "The Annunciation", "The Visitation", "The Nativity",
                "The Presentation", "The Finding in the Temple");

        final String title;
        final Material material;
        final String reward;
        final List<String> decades;

        Mysteries(String title, Material material, String reward, String... decades) {
            this.title = title;
            this.material = material;
            this.reward = reward;
            this.decades = List.of(decades);
        }
    }

    private static final class PrayerMenu implements InventoryHolder {
        private final Inventory inventory = Bukkit.createInventory(this, 27, Component.text("Rosary"));
        private Mysteries mysteries;
        private int section;
        private int prayer;
        private boolean complete;

        PrayerMenu() {
            for (Mysteries option : Mysteries.values()) {
                inventory.setItem(10 + 2 * option.ordinal(), icon(option.material, option.title + " Mysteries",
                        NamedTextColor.GOLD, null, option.reward));
            }
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        private List<String> prayers() {
            return switch (section) {
                case 0 -> OPENING;
                case SECTION_COUNT - 1 -> CLOSING;
                default -> DECADE;
            };
        }

        private void render() {
            inventory.clear();
            String heading = switch (section) {
                case 0 -> "Opening Prayers";
                case SECTION_COUNT - 1 -> "Closing Prayers";
                default -> mysteries.decades.get(section - 1);
            };
            inventory.setItem(4, icon(Material.BOOK, heading, NamedTextColor.GOLD, null,
                    mysteries.title + " Mysteries · Section " + (section + 1) + " of " + SECTION_COUNT));
            List<String> prayers = prayers();
            for (int index = 0; index < prayers.size(); index++) {
                Material material = index == prayer ? Material.LIME_DYE
                        : index < prayer ? Material.GREEN_DYE : Material.GRAY_DYE;
                NamedTextColor color = index == prayer ? NamedTextColor.GREEN
                        : index < prayer ? NamedTextColor.DARK_GREEN : NamedTextColor.GRAY;
                String status = index == prayer ? "Click to pray" : index < prayer ? "Completed" : "Pray in order";
                String skin = index == prayer ? "rosary_bead_next"
                        : index < prayer ? "rosary_bead_complete" : "rosary_bead_pending";
                inventory.setItem(FIRST_PRAYER_SLOT + index, icon(material,
                        (index + 1) + ". " + prayers.get(index), color, skin, status));
            }
        }
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (!event.getAction().isRightClick() || item == null
                || !item.getPersistentDataContainer().has(KEY, PersistentDataType.BOOLEAN)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!(player.getOpenInventory().getTopInventory().getHolder(false) instanceof PrayerMenu)) {
            player.openInventory(new PrayerMenu().getInventory());
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof PrayerMenu menu)) return;
        event.setCancelled(true);
        if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) return;
        if (menu.complete) return;
        int slot = event.getRawSlot();
        if (menu.mysteries == null) {
            for (Mysteries option : Mysteries.values()) {
                if (slot != 10 + 2 * option.ordinal()) continue;
                menu.mysteries = option;
                menu.render();
                return;
            }
            return;
        }
        if (slot != FIRST_PRAYER_SLOT + menu.prayer) return;
        if (++menu.prayer == menu.prayers().size()) {
            menu.prayer = 0;
            if (++menu.section == SECTION_COUNT) {
                menu.complete = true;
                Player player = (Player) event.getWhoClicked();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline() || player.isDead()) return;
                    if (player.getOpenInventory().getTopInventory().equals(menu.inventory)) player.closeInventory();
                    grant(player, menu.mysteries);
                });
                return;
            }
        }
        menu.render();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof PrayerMenu) event.setCancelled(true);
    }

    private void refreshPrayerGlow() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isDead()
                    || !(player.getOpenInventory().getTopInventory().getHolder(false) instanceof PrayerMenu menu)
                    || menu.complete
                    || (menu.mysteries != Mysteries.LUMINOUS && menu.mysteries != Mysteries.JOYFUL)) continue;

            for (Player target : nearbyPlayers(player)) {
                target.addPotionEffect(new PotionEffect(
                        PotionEffectType.GLOWING, GLOW_REFRESH_TICKS + 1, 0, false, false, false));
            }
        }
    }

    private void grant(Player player, Mysteries mysteries) {
        player.sendMessage(Component.text("You completed the " + mysteries.title + " Mysteries."));
        switch (mysteries) {
            case GLORIOUS -> gravestones.teleportToLatest(player);
            case SORROWFUL -> {
                if (player.getHealth() < 1) player.setHealth(1);
                player.getPersistentDataContainer().set(
                        PROTECTED_UNTIL, PersistentDataType.LONG, System.currentTimeMillis() + 300_000);
            }
            case LUMINOUS -> nearbyPlayers(player).forEach(Rosary::bless);
            case JOYFUL -> nearbyPlayers(player).forEach(Rosary::renew);
        }
    }

    private static List<Player> nearbyPlayers(Player player) {
        Location center = player.getLocation();
        return center.getWorld().getPlayers().stream()
                .filter(target -> !target.isDead() && target.getLocation().distanceSquared(center) <= 400)
                .toList();
    }

    private static void bless(Player player) {
        Map.of(PotionEffectType.SPEED, 3, PotionEffectType.RESISTANCE, 3, PotionEffectType.NIGHT_VISION, 1,
                PotionEffectType.REGENERATION, 1, PotionEffectType.HASTE, 3, PotionEffectType.JUMP_BOOST, 2,
                PotionEffectType.STRENGTH, 3, PotionEffectType.ABSORPTION, 5, PotionEffectType.FIRE_RESISTANCE, 1)
                .forEach((effect, level) -> player.addPotionEffect(new PotionEffect(effect, 3 * 60 * 20, level - 1)));
    }

    private static void renew(Player player) {
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(20);
        player.setSaturation(20);
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.getType().getEffectCategory() == PotionEffectType.Category.HARMFUL) {
                player.removePotionEffect(effect.getType());
            }
        }
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || !(item.getItemMeta() instanceof Damageable meta) || !meta.hasDamage()) continue;
            if (!meta.getPersistentDataContainer().isEmpty() || meta.hasCustomModelData() || meta.hasItemModel()) continue;
            meta.setDamage(0);
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
        }
        player.giveExpLevels(10);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    @SuppressWarnings("removal")
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isProtected(player)) return;
        double allowed = Math.max(0, player.getHealth() - 1);
        double excess = event.getFinalDamage() - allowed;
        if (excess > 0) {
            // Lower the base contribution without recalculating armor or absorption modifiers.
            var base = EntityDamageEvent.DamageModifier.BASE;
            event.setDamage(base, Math.max(0, event.getDamage(base) - excess));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        if (!isProtected(event.getEntity())) return;
        event.setReviveHealth(1);
        event.setCancelled(true);
    }

    private static boolean isProtected(Player player) {
        return player.getPersistentDataContainer().getOrDefault(PROTECTED_UNTIL, PersistentDataType.LONG, 0L)
                > System.currentTimeMillis();
    }

    private static List<String> decade() {
        List<String> prayers = new ArrayList<>();
        prayers.add(OUR_FATHER);
        prayers.addAll(Collections.nCopies(10, HAIL_MARY));
        prayers.add(GLORY_BE);
        prayers.add("Fatima Prayer");
        return List.copyOf(prayers);
    }

    private static ItemStack icon(Material material, String name, NamedTextColor color, String skin, String lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.customName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text(lore, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
            if (skin != null) AlchemyItems.skin(meta, skin);
        });
        return item;
    }
}
