package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

final class TransmutationTablet implements Listener {
    static final NamespacedKey KEY = new NamespacedKey("bullshitadditions", "transmutation_tablet");

    private final TransmutationTable table;

    TransmutationTablet(TransmutationTable table) {
        this.table = table;
    }

    static ItemStack createItem() {
        ItemStack item = new ItemStack(Material.POPPED_CHORUS_FRUIT);
        item.editMeta(meta -> {
            meta.displayName(Component.text("Transmutation Tablet", NamedTextColor.LIGHT_PURPLE));
            meta.lore(java.util.List.of(Component.text("Right-click to transmute", NamedTextColor.GRAY)));
            AlchemyItems.skin(meta, "transmutation_tablet");
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.BOOLEAN, true);
        });
        return item;
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()
                || event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY) return;
        ItemStack item = event.getItem();
        if (item == null || !item.getPersistentDataContainer().has(KEY, PersistentDataType.BOOLEAN)) return;
        event.setCancelled(true);
        table.open(event.getPlayer());
    }
}
