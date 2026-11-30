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
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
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
    private static final int RED = 2;
    private static final NamespacedKey PERKS = AlchemyItems.key("matter_armor_perks");
    private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    // Longer than the client’s night vision flicker threshold, with room between refreshes.
    private static final PotionEffect NIGHT_VISION = new PotionEffect(
            PotionEffectType.NIGHT_VISION, 320, 0, true, false, false);

    private final Set<UUID> armorNightVision = new HashSet<>();
    private UUID updatingNightVision;

    static void applyPerks(LeatherArmorMeta meta, Material piece, boolean red) {
        meta.setUnbreakable(true);
        meta.setDamageResistantTypes(Registry.DAMAGE_TYPE.getTag(DamageTypeTagKeys.IS_FIRE));
        if (meta instanceof Damageable damage) {
            damage.resetDamage();
            damage.setMaxDamage(null);
        }

        List<Component> existingLore = meta.lore();
        List<Component> lore = existingLore == null ? new ArrayList<>() : new ArrayList<>(existingLore);
        switch (piece) {
            case LEATHER_HELMET -> {
                lore.add(perk("Underwater breathing"));
                if (red) lore.add(perk("Night vision"));
            }
            case LEATHER_CHESTPLATE -> lore.add(perk(red
                    ? "Fire, magma block, and lava immunity" : "Fire and magma block immunity"));
            case LEATHER_LEGGINGS -> {
                meta.addAttributeModifier(Attribute.MOVEMENT_SPEED, new AttributeModifier(
                        AlchemyItems.key("matter_leggings_speed"), red ? 0.20 : 0.10,
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.LEGS));
                lore.add(perk(red ? "+20% movement speed" : "+10% movement speed"));
            }
            case LEATHER_BOOTS -> {
                lore.add(perk("Fall damage immunity"));
                if (red) {
                    meta.addAttributeModifier(Attribute.JUMP_STRENGTH, new AttributeModifier(
                            AlchemyItems.key("matter_boots_jump"), 0.12,
                            AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.FEET));
                    lore.add(perk("Higher jump"));
                }
            }
            default -> throw new IllegalArgumentException("Unexpected matter armor material " + piece);
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(PERKS, PersistentDataType.BOOLEAN, true);
    }

    private static Component perk(String description) {
        return Component.text(description, NamedTextColor.GRAY);
    }

    private static boolean upgrade(ItemStack item) {
        int tier = ExpansionItems.armorTier(item);
        if (tier == 0 || item.getPersistentDataContainer().has(PERKS, PersistentDataType.BOOLEAN)) return false;
        return item.editMeta(LeatherArmorMeta.class, meta -> applyPerks(meta, item.getType(), tier == RED));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        PlayerInventory inventory = event.getPlayer().getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (upgrade(item)) inventory.setItem(slot, item);
        }
        refresh(event.getPlayer());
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
            case FALL -> ExpansionItems.armorTier(inventory.getBoots()) > 0;
            case DROWNING -> ExpansionItems.armorTier(inventory.getHelmet()) > 0;
            case FIRE, FIRE_TICK, HOT_FLOOR -> ExpansionItems.armorTier(inventory.getChestplate()) > 0;
            case LAVA -> ExpansionItems.armorTier(inventory.getChestplate()) == RED;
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

        int helmet = ExpansionItems.armorTier(inventory.getHelmet());
        if (helmet > 0 && player.getRemainingAir() < player.getMaximumAir()) {
            player.setRemainingAir(player.getMaximumAir());
        }
        if (helmet == RED) {
            UUID id = player.getUniqueId();
            if (armorNightVision.contains(id) || !player.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
                updatingNightVision = id;
                try {
                    if (player.addPotionEffect(NIGHT_VISION)) armorNightVision.add(id);
                } finally {
                    updatingNightVision = null;
                }
            }
        } else {
            clearVision(player);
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
