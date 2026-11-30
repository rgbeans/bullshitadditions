package com.rgbeans.bullshit.bullshitadditions;

import io.papermc.paper.registry.keys.tags.DamageTypeTagKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class MatterArmor implements Listener {
    private static final int GREEN = ExpansionItems.GREEN_MATTER_TIER;
    static final NamespacedKey LEGACY_PERKS = AlchemyItems.key("matter_armor_perks");
    private static final NamespacedKey CURRENT_ARMOR = AlchemyItems.key("matter_armor_updated");
    private static final NamespacedKey JUMP = AlchemyItems.key("matter_boots_jump");
    private static final NamespacedKey LEGACY_SPEED = AlchemyItems.key("matter_leggings_speed");
    private static final List<Component> LEGACY_LORE = List.of(
            perk("Underwater breathing"), perk("Night vision"), perk("Fire and magma block immunity"),
            perk("Fire, magma block, and lava immunity"), perk("+10% movement speed"), perk("+20% movement speed"),
            perk("Fall damage immunity"), perk("Higher jump"));
    private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    // Longer than the client’s night vision flicker threshold, with room between refreshes.
    private static final PotionEffect NIGHT_VISION = new PotionEffect(
            PotionEffectType.NIGHT_VISION, 320, 0, true, false, false);

    private final Set<UUID> armorNightVision = new HashSet<>();
    private UUID updatingNightVision;

    static void applyPerks(LeatherArmorMeta meta, Material piece, int tier) {
        meta.setUnbreakable(true);
        meta.setDamageResistantTypes(Registry.DAMAGE_TYPE.getTag(DamageTypeTagKeys.IS_FIRE));
        if (meta instanceof Damageable damage) {
            damage.resetDamage();
            damage.setMaxDamage(null);
        }
        var data = meta.getPersistentDataContainer();
        if (data.has(LEGACY_PERKS, PersistentDataType.BOOLEAN)) {
            removeLegacyPerks(meta);
            data.remove(LEGACY_PERKS);
        }
        if (tier == GREEN) applyGreenPerks(meta, piece);
        data.set(CURRENT_ARMOR, PersistentDataType.INTEGER, 1);
    }

    private static void applyGreenPerks(LeatherArmorMeta meta, Material piece) {
        List<Component> existingLore = meta.lore();
        List<Component> lore = existingLore == null ? new ArrayList<>() : new ArrayList<>(existingLore);
        switch (piece) {
            case LEATHER_HELMET -> {
                lore.add(perk("Underwater breathing"));
                lore.add(perk("Night vision and health regeneration"));
            }
            case LEATHER_CHESTPLATE -> {
                lore.add(perk("Fire, magma block, and lava immunity"));
                lore.add(perk("Restores hunger"));
            }
            case LEATHER_LEGGINGS -> lore.add(perk("Sneak to dive faster and repel hostile mobs"));
            case LEATHER_BOOTS -> {
                meta.addAttributeModifier(Attribute.JUMP_STRENGTH, new AttributeModifier(
                        JUMP, 0.12, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.FEET));
                // Passive descent by default, with the leggings able to accelerate a sneaking player.
                meta.addAttributeModifier(Attribute.GRAVITY, new AttributeModifier(
                        AlchemyItems.key("green_matter_boots_gravity"), -0.35,
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.FEET));
                lore.add(perk("Fall damage immunity"));
                lore.add(perk("Higher jumps and slower falls"));
            }
            default -> throw new IllegalArgumentException("Unexpected matter armor material " + piece);
        }
        meta.lore(lore);
    }

    private static void removeLegacyPerks(LeatherArmorMeta meta) {
        List<Component> lore = meta.lore();
        if (lore != null) {
            var preserved = new ArrayList<>(lore);
            preserved.removeAll(LEGACY_LORE);
            meta.lore(preserved.isEmpty() ? null : preserved);
        }
        removeModifier(meta, Attribute.MOVEMENT_SPEED, LEGACY_SPEED);
        removeModifier(meta, Attribute.JUMP_STRENGTH, JUMP);
    }

    private static void removeModifier(LeatherArmorMeta meta, Attribute attribute, NamespacedKey key) {
        var modifiers = meta.getAttributeModifiers(attribute);
        if (modifiers == null) return;
        for (var modifier : modifiers) {
            if (modifier.getKey().equals(key)) meta.removeAttributeModifier(attribute, modifier);
        }
    }

    private static Component perk(String description) {
        return Component.text(description, NamedTextColor.GRAY);
    }

    private static boolean upgrade(ItemStack item) {
        int tier = ExpansionItems.armorTier(item);
        if (tier == 0 || item.getPersistentDataContainer().has(CURRENT_ARMOR, PersistentDataType.INTEGER)) return false;
        return item.editMeta(LeatherArmorMeta.class, meta -> applyPerks(meta, item.getType(), tier));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        PlayerInventory inventory = event.getPlayer().getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (upgrade(item)) inventory.setItem(slot, item);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        if (ExpansionItems.armorTier(event.getItem()) > 0) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        PlayerInventory inventory = player.getInventory();
        boolean immune = switch (event.getCause()) {
            case FALL -> green(inventory.getBoots());
            case DROWNING -> green(inventory.getHelmet());
            case FIRE, FIRE_TICK, HOT_FLOOR, LAVA -> green(inventory.getChestplate());
            default -> false;
        };
        if (!immune) return;
        event.setCancelled(true);
        switch (event.getCause()) {
            case FIRE, FIRE_TICK, LAVA -> player.setFireTicks(0);
            default -> { }
        }
    }

    void refresh() {
        for (Player player : Bukkit.getOnlinePlayers()) refresh(player);
    }

    private void refresh(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack item = inventory.getItem(slot);
            if (upgrade(item)) inventory.setItem(slot, item);
        }

        if (player.isDead()) return;
        if (green(inventory.getHelmet())) {
            if (player.getRemainingAir() < player.getMaximumAir()) player.setRemainingAir(player.getMaximumAir());
            if (player.getHealth() < player.getAttribute(Attribute.MAX_HEALTH).getValue()) {
                player.heal(2, EntityRegainHealthEvent.RegainReason.MAGIC);
            }
            grantVision(player);
        } else {
            clearVision(player);
        }
        if (green(inventory.getChestplate()) && player.getFoodLevel() < 20) restoreHunger(player);
    }

    private static boolean green(ItemStack item) {
        return ExpansionItems.armorTier(item) == GREEN;
    }

    private static void restoreHunger(Player player) {
        int current = player.getFoodLevel();
        var event = new FoodLevelChangeEvent(player, Math.min(current + 2, 20));
        if (!event.callEvent()) return;
        int level = Math.clamp(event.getFoodLevel(), 0, 20);
        player.setFoodLevel(level);
        if (level > current) player.setSaturation(Math.min(level, player.getSaturation() + 2));
    }

    void tickLeggings() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isSneaking() || player.isDead() || !green(player.getInventory().getLeggings())) continue;

            var velocity = player.getVelocity();
            if (player.getFallDistance() > 0.1f && velocity.getY() > -1.2 && !player.isOnGround()
                    && !player.isFlying() && !player.isGliding() && !player.isInWater() && !player.isInsideVehicle()) {
                player.setVelocity(velocity.setY(-1.2));
            }

            var center = player.getLocation().toVector();
            for (var entity : player.getNearbyEntities(3.5, 3.5, 3.5)) {
                if (!(entity instanceof Enemy) || entity.isDead()) continue;
                var away = entity.getLocation().toVector().subtract(center).setY(0);
                if (away.lengthSquared() < 1e-6) continue;
                entity.setVelocity(entity.getVelocity().add(away.normalize().multiply(0.35)));
            }
        }
    }

    private void grantVision(Player player) {
        UUID id = player.getUniqueId();
        if (!armorNightVision.contains(id) && player.hasPotionEffect(PotionEffectType.NIGHT_VISION)) return;
        updatingNightVision = id;
        try {
            if (player.addPotionEffect(NIGHT_VISION)) armorNightVision.add(id);
        } finally {
            updatingNightVision = null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPotionEffect(EntityPotionEffectEvent event) {
        if (event.getModifiedType() != PotionEffectType.NIGHT_VISION || !(event.getEntity() instanceof Player player)) return;
        UUID id = player.getUniqueId();
        if (id.equals(updatingNightVision)) return;
        if (event.getAction() != EntityPotionEffectEvent.Action.CHANGED || event.isOverride()) {
            armorNightVision.remove(id);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clearVision(event.getPlayer());
    }

    void clear() {
        for (Player player : Bukkit.getOnlinePlayers()) clearVision(player);
    }

    private void clearVision(Player player) {
        if (armorNightVision.remove(player.getUniqueId())) player.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }
}
