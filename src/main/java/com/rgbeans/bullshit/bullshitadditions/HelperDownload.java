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
    private static final String UPDATER_CHANNEL = "bullshitadditions:helper_updates";

    private final JavaPlugin plugin;

    HelperDownload(JavaPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, UPDATER_CHANNEL);
    }

    static void sendLink(Player player) {
        sendLink(player, "Download the Fabric helper", " for Litematica wand support and custom item textures.");
    }

    private static void sendLink(Player player, String label, String explanation) {
        player.sendMessage(Component.text(label, NamedTextColor.AQUA)
                .clickEvent(ClickEvent.openUrl(RELEASE_URL))
                .hoverEvent(HoverEvent.showText(Component.text("Open the latest release and download the schematic-helper JAR.")))
                .append(Component.text(explanation, NamedTextColor.GRAY)
                        .clickEvent(ClickEvent.openUrl(RELEASE_URL))));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Fabric announces its play channels shortly after joining.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            if (!SchematicWand.hasHelper(player)) {
                sendLink(player);
            } else if (!player.getListeningPluginChannels().contains(UPDATER_CHANNEL)) {
                sendLink(player, "Update your Fabric helper", " once to enable automatic updates. Restart Minecraft after replacing the JAR.");
            }
        }, 60);
    }
}
