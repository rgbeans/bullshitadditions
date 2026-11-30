package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

final class HelperDownload implements Listener {
    private static final String RELEASE_URL = "https://github.com/rgbeans/bullshitadditions/releases/latest";

    private final JavaPlugin plugin;

    HelperDownload(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    static void sendLink(Player player) {
        player.sendMessage(Component.text("Download the Fabric helper", NamedTextColor.AQUA)
                .clickEvent(ClickEvent.openUrl(RELEASE_URL))
                .hoverEvent(HoverEvent.showText(Component.text("Open the latest release and download the schematic-helper JAR.")))
                .append(Component.text(" for Litematica wand support and custom item textures.", NamedTextColor.GRAY)
                        .clickEvent(ClickEvent.openUrl(RELEASE_URL))));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Fabric announces its play channels shortly after joining.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && !SchematicWand.hasHelper(player)) sendLink(player);
        }, 60);
    }
}
